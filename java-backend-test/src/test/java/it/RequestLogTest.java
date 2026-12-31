package it;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** 接口记录：状态码、耗时、只记录一次，以及不影响主项目 */
class RequestLogTest extends ConsoleTestBase {

    private static final Pattern RECORD = Pattern.compile("\"method\":\"(\\w+)\",\"path\":\"([^\"]*)\",\"params\":(.*?),\"status\":(\\d+),\"durationMs\":(\\d+)}");

    private static ConfigurableApplicationContext runWeb(String... args) {
        String[] all = new String[args.length + 1];
        all[0] = "--server.port=0";
        System.arraycopy(args, 0, all, 1, args.length);
        return new SpringApplicationBuilder(TestApp.class, WebEndpoints.class).web(WebApplicationType.SERVLET).run(all);
    }

    private static int mainPort(ConfigurableApplicationContext context) {
        return Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
    }

    /** 每条记录写成“方法 地址 参数 状态码”。记录在返回内容之后才写入，所以要等够条数，再确认没有多余的 */
    private List<String> records(int console, int expected) throws Exception {
        List<String> found = List.of();
        for (int i = 0; i < 50 && found.size() < expected; i++) {
            Thread.sleep(20);
            found = read(console);
        }
        Thread.sleep(100);
        return read(console);
    }

    private List<String> read(int console) throws Exception {
        return RECORD.matcher(get(console, "/api/requests?after=0").body()).results()
                .map(m -> m.group(1) + " " + m.group(2) + " " + m.group(3) + " " + m.group(4)).toList();
    }

    private long duration(int console) throws Exception {
        Matcher matcher = RECORD.matcher(get(console, "/api/requests?after=0").body());
        assertTrue(matcher.find());
        return Long.parseLong(matcher.group(5));
    }

    @ParameterizedTest
    @CsvSource({ "/ok,200,0", "/slow,200,120", "/none,404,0", "/throw,500,0", "/conflict,409,0", "/denied,403,0",
            "/callable,200,120", "/callable-throw,500,0", "/deferred-timeout,503,100", "/raw-async,202,50" })
    void 状态码与客户端收到的一致且只记录一次(String path, int status, long minDuration) throws Exception {
        try (var context = runWeb(console())) {
            int console = port(context);
            login(console, PASSWORD);
            assertEquals(status, get(mainPort(context), path).statusCode());
            assertEquals(List.of("GET " + path + " [] " + status), records(console, 1));
            long duration = duration(console);
            // 计时精度不同，允许少几毫秒
            assertTrue(duration >= minDuration - 5 && duration < 5000, "耗时 " + duration);
        }
    }

    @Test
    void 已经开始返回内容后出错() throws Exception {
        try (var context = runWeb(console())) {
            int console = port(context);
            login(console, PASSWORD);
            assertThrows(IOException.class, () -> get(mainPort(context), "/committed"));
            assertEquals(List.of("GET /committed [] 200"), records(console, 1));
        }
    }

    @Test
    void 不读取表单请求体() throws Exception {
        try (var context = runWeb(console())) {
            int console = port(context);
            login(console, PASSWORD);
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + mainPort(context) + "/form?b=2&token=abc"))
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("a=1")).build();
            assertEquals("{a=1, b=2, token=abc}", client.send(request, HttpResponse.BodyHandlers.ofString()).body());
            assertEquals(List.of("POST /form [[\"b\",\"2\"],[\"token\",\"******\"]] 200"), records(console, 1));
        }
    }

    @Test
    void 排除的地址和contextPath() throws Exception {
        try (var context = runWeb(console("--server.servlet.context-path=/app", "--spring-jmx-console.request-log.exclude=/slow/**, none"))) {
            int console = port(context);
            int main = mainPort(context);
            login(console, PASSWORD);
            for (String path : List.of("/app/slow", "/app/slow/x", "/app/none", "/app/ok;jsessionid=SECRET", "/app/%E8%AE%A2%E5%8D%95")) get(main, path);
            assertEquals(List.of("GET /app/ok [] 200", "GET /app/订单 [] 404"), records(console, 2));
        }
    }

    @Test
    void 条数上限和清空() throws Exception {
        try (var context = runWeb(console("--spring-jmx-console.request-log.max-size=2"))) {
            int console = port(context);
            int main = mainPort(context);
            assertEquals(401, get(console, "/api/requests?after=0").statusCode());
            assertEquals(401, send("DELETE", console, "/api/requests", "").statusCode());
            login(console, PASSWORD);
            assertTrue(get(console, "/api/session").body().contains("\"requestLogUnavailable\":null"));
            for (int i = 0; i < 3; i++) get(main, "/ok?i=" + i);
            assertEquals(List.of("GET /ok [[\"i\",\"1\"]] 200", "GET /ok [[\"i\",\"2\"]] 200"), records(console, 2));
            assertEquals(400, get(console, "/api/requests").statusCode());
            assertEquals(400, get(console, "/api/requests?after=x").statusCode());

            assertEquals(204, send("DELETE", console, "/api/requests", "").statusCode());
            assertEquals(List.of(), read(console));
            get(main, "/ok");
            assertEquals(1, records(console, 1).size());
        }
    }

    @Test
    void 只读模式不能清空() throws Exception {
        try (var context = runWeb(console("--spring-jmx-console.read-only=true"))) {
            int console = port(context);
            login(console, PASSWORD);
            get(mainPort(context), "/ok");
            assertEquals(403, send("DELETE", console, "/api/requests", "").statusCode());
            assertEquals(1, records(console, 1).size());
        }
    }

    @Test
    void 关闭接口记录() throws Exception {
        try (var context = runWeb(console("--spring-jmx-console.request-log.enabled=false"))) {
            int console = port(context);
            login(console, PASSWORD);
            assertEquals(200, get(mainPort(context), "/ok").statusCode());
            assertTrue(get(console, "/api/session").body().contains("request-log.enabled=false"));
            HttpResponse<String> response = get(console, "/api/requests?after=0");
            assertEquals(404, response.statusCode());
            assertTrue(response.body().contains("\"code\":\"REQUEST_LOG_UNAVAILABLE\""), response.body());
        }
    }

    @Test
    void 控制台没有启动时主项目照常处理请求() throws Exception {
        for (String[] args : new String[][] { {}, console("--spring-jmx-console.request-log.max-size=abc") }) {
            try (var context = runWeb(args)) {
                assertEquals(-1, port(context));
                assertEquals("ok", get(mainPort(context), "/ok").body());
                assertEquals(500, get(mainPort(context), "/throw").statusCode());
                assertEquals("ok", get(mainPort(context), "/callable").body());
            }
        }
    }
}
