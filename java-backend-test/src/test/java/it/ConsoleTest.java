package it;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.net.CookieManager;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.liangwj.spring.jmxConsole.JmxConsoleLifecycle;

/** 在真实的 Spring Boot 应用中测试组件，每个支持的 Boot 版本都运行一遍 */
class ConsoleTest {

    private static final String PASSWORD = "test-password";

    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    private static ConfigurableApplicationContext run(WebApplicationType type, String... args) {
        List<String> all = new ArrayList<>(List.of("--server.port=0", "--spring.application.name=测试应用"));
        all.addAll(List.of(args));
        return new SpringApplicationBuilder(TestApp.class).web(type).run(all.toArray(String[]::new));
    }

    private static String[] console(String... more) {
        return consoleOnPort("0", more);
    }

    /** 同一个参数不能传两次，Spring 会用逗号合并它们的值 */
    private static String[] consoleOnPort(String port, String... more) {
        List<String> all = new ArrayList<>(List.of("--spring-jmx-console.port=" + port, "--spring-jmx-console.address=127.0.0.1",
                "--spring-jmx-console.password=" + PASSWORD));
        all.addAll(List.of(more));
        return all.toArray(String[]::new);
    }

    private static int port(ConfigurableApplicationContext context) {
        return context.getBean(JmxConsoleLifecycle.class).getPort();
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send("POST", port, path, body);
    }

    private HttpResponse<String> send(String method, int port, String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> login(int port, String password) throws Exception {
        return post(port, "/api/login", "{\"username\":\"admin\",\"password\":\"" + password + "\"}");
    }

    @Test
    void 运行的是指定的Boot版本() {
        assertEquals(System.getProperty("expected-boot-version"), SpringBootVersion.getVersion());
    }

    @ParameterizedTest
    @EnumSource(value = WebApplicationType.class, names = { "SERVLET", "NONE" })
    void 登录_读取会话_退出(WebApplicationType type) throws Exception {
        try (var context = run(type, console("--spring.jmx.enabled=true", "--spring-jmx-console.read-only=true"))) {
            int port = port(context);
            assertEquals("{\"status\":\"UP\"}", get(port, "/api/health").body());
            assertEquals(401, get(port, "/api/session").statusCode());

            HttpResponse<String> login = login(port, PASSWORD);
            assertEquals(204, login.statusCode(), login.body());
            String cookie = login.headers().firstValue("Set-Cookie").orElseThrow();
            assertTrue(cookie.matches("JMX_CONSOLE_[0-9a-f]{8}=[\\w-]{43}; Path=/; HttpOnly; SameSite=Strict"), cookie);

            String session = get(port, "/api/session").body();
            assertEquals("{\"user\":\"admin\",\"application\":\"测试应用\",\"host\":\"" + InetAddress.getLocalHost().getHostName()
                    + "\",\"pid\":" + ProcessHandle.current().pid()
                    + ",\"readOnly\":true,\"springJmxEnabled\":true,\"requestLogUnavailable\":\"接口记录尚未实现\"}", session);

            assertEquals(204, post(port, "/api/logout", "").statusCode());
            assertEquals(401, get(port, "/api/session").statusCode());
        }
    }

    @Test
    void 退出后原来的令牌不能再用() throws Exception {
        try (var context = run(WebApplicationType.NONE, console())) {
            int port = port(context);
            String cookie = login(port, PASSWORD).headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
            post(port, "/api/logout", "");
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/session")).header("Cookie", cookie).build();
            assertEquals(401, HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }

    @Test
    void 连续登录失败后要等待() throws Exception {
        try (var context = run(WebApplicationType.NONE, console())) {
            int port = port(context);
            for (int i = 0; i < 4; i++) {
                HttpResponse<String> failed = login(port, "wrong");
                assertEquals(401, failed.statusCode());
                assertEquals("{\"code\":\"LOGIN_FAILED\",\"message\":\"账号或密码错误\"}", failed.body());
            }
            HttpResponse<String> locked = login(port, "wrong");
            assertEquals(429, locked.statusCode());
            assertTrue(locked.body().contains("\"code\":\"TOO_MANY_ATTEMPTS\"") && locked.body().contains("\"retryAfter\":30"), locked.body());
            assertEquals(429, login(port, PASSWORD).statusCode());
        }
    }

    @ParameterizedTest
    @EnumSource(value = WebApplicationType.class, names = { "SERVLET", "NONE" })
    void 读写Spring的MBean(WebApplicationType type) throws Exception {
        try (var context = run(type, console("--spring.jmx.enabled=true"))) {
            int port = port(context);
            assertEquals(401, get(port, "/api/mbeans").statusCode());
            login(port, PASSWORD);
            assertTrue(get(port, "/api/mbeans").body().contains("{\"name\":\"it:type=Counter\",\"className\":\"it.Counter\","
                    + "\"attributeCount\":3,\"operationCount\":2,\"description\":\"计数器\",\"builtin\":false}"));

            String detail = get(port, "/api/mbeans/detail?name=it:type=Counter").body();
            assertTrue(detail.contains("\"options\":[\"UP\",\"DOWN\"]"), detail);
            assertTrue(detail.contains("{\"name\":\"amount\",\"type\":\"int\""), detail);

            String count = "{\"name\":\"it:type=Counter\",\"attr\":\"Count\",\"value\":\"5\"}";
            assertEquals(204, send("PUT", port, "/api/mbeans/attributes", count).statusCode());
            assertEquals(204, send("PUT", port, "/api/mbeans/attributes", count.replace("Count\"", "Mode\"").replace("5", "DOWN")).statusCode());
            String added = post(port, "/api/mbeans/invoke",
                    "{\"name\":\"it:type=Counter\",\"operation\":\"add\",\"signature\":[\"int\"],\"args\":[\"3\"]}").body();
            assertTrue(added.contains("\"value\":{\"kind\":\"simple\",\"type\":\"int\",\"text\":\"8\"}"), added);
            String values = get(port, "/api/mbeans/attributes?name=it:type=Counter").body();
            assertTrue(values.contains("\"text\":\"8\"") && values.contains("\"text\":\"DOWN\"") && values.contains("列表 · 2 项：1, 2"), values);
            HttpResponse<String> failed = post(port, "/api/mbeans/invoke",
                    "{\"name\":\"it:type=Counter\",\"operation\":\"fail\",\"signature\":[],\"args\":[]}");
            assertEquals(500, failed.statusCode());
            assertEquals("{\"code\":\"OPERATION_FAILED\",\"message\":\"java.lang.IllegalStateException: 演示用的异常\"}", failed.body());
        }
    }

    @Test
    void JVM状态() throws Exception {
        try (var context = run(WebApplicationType.NONE, console())) {
            int port = port(context);
            for (String path : new String[] { "/api/summary", "/api/memory", "/api/threads", "/api/threads/dump", "/api/metrics?range=1h" }) {
                assertEquals(401, get(port, path).statusCode(), path);
            }
            login(port, PASSWORD);
            assertTrue(get(port, "/api/summary").body().contains("\"javaVersion\":\"" + System.getProperty("java.version") + "\""));
            assertTrue(get(port, "/api/memory").body().contains("{\"id\":\"heap\",\"name\":\"堆\""));
            assertTrue(get(port, "/api/threads").body().contains("\"name\":\"jmx-console-sampler\""));
            assertTrue(get(port, "/api/threads/" + Thread.currentThread().getId()).body().contains("ConsoleTest"));
            assertEquals(404, get(port, "/api/threads/999999").statusCode());
            assertEquals("[]", get(port, "/api/threads/deadlocks").body());
            assertTrue(get(port, "/api/threads/dump").body().contains("\" #" + Thread.currentThread().getId() + " "));
            String metrics = get(port, "/api/metrics?range=10m&series=threads.live&series=none").body();
            assertTrue(metrics.matches("\\{\"now\":\\d+,\"interval\":5000,\"times\":\\[.*],\"series\":\\{\"threads.live\":\\[.*],\"none\":\\[.*]}}"), metrics);
            assertEquals(400, get(port, "/api/metrics?range=1y").statusCode());
        }
        // 主项目关闭后不再采样
        for (int i = 0; i < 50 && hasSampler(); i++) Thread.sleep(20);
        assertFalse(hasSampler());
    }

    private static boolean hasSampler() {
        return Thread.getAllStackTraces().keySet().stream().anyMatch(t -> t.getName().equals("jmx-console-sampler"));
    }

    @Test
    void 只读模式不能修改MBean() throws Exception {
        try (var context = run(WebApplicationType.NONE, console("--spring.jmx.enabled=true", "--spring-jmx-console.read-only=true"))) {
            int port = port(context);
            login(port, PASSWORD);
            assertEquals(403, send("PUT", port, "/api/mbeans/attributes", "{\"name\":\"it:type=Counter\",\"attr\":\"Count\",\"value\":\"5\"}").statusCode());
            assertEquals(403, post(port, "/api/mbeans/invoke",
                    "{\"name\":\"it:type=Counter\",\"operation\":\"add\",\"signature\":[\"int\"],\"args\":[\"3\"]}").statusCode());
            assertEquals(1, context.getBean(Counter.class).getCount());
        }
    }

    @Test
    void 主项目的首页不受影响() throws Exception {
        try (var context = run(WebApplicationType.SERVLET, console())) {
            int main = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
            assertEquals("主项目的首页", get(main, "/").body().trim());
            assertFalse(get(port(context), "/").body().contains("主项目"));
            assertEquals(404, get(main, "/api/health").statusCode());
        }
    }

    @Test
    void 主项目关闭后端口释放() throws Exception {
        var context = run(WebApplicationType.NONE, console());
        int port = port(context);
        context.close();
        try (ServerSocket socket = new ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))) {
            assertEquals(port, socket.getLocalPort());
        }
    }

    /** 启动主项目，确认它正常运行而控制台没有启动，返回日志 */
    private String notStarted(String... args) {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try (var context = run(WebApplicationType.SERVLET, args)) {
            assertTrue(context.isRunning());
            assertEquals(-1, port(context));
        } finally {
            System.setOut(original);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    private static void assertContains(String log, String... texts) {
        for (String text : texts) assertTrue(log.contains(text), () -> "日志中没有“" + text + "”：\n" + log);
    }

    @Test
    void 没有端口或密码时不启动() {
        assertContains(notStarted(), "没有配置 spring-jmx-console.port");
        assertContains(notStarted("--spring-jmx-console.port=0"), "没有配置密码");
        assertContains(notStarted("--spring-jmx-console.port=0", "--spring-jmx-console.password="), "没有配置密码");
        assertContains(notStarted("--spring-jmx-console.port=0", "--spring-jmx-console.password=${NOT_DEFINED_PASSWORD}"),
                "没有配置密码", "NOT_DEFINED_PASSWORD");
    }

    @Test
    void 启动失败时主项目照常运行() throws Exception {
        try (ServerSocket used = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            assertContains(notStarted(consoleOnPort(String.valueOf(used.getLocalPort()))), "JMX 控制台启动失败", "BindException");
        }
        assertContains(notStarted(consoleOnPort("abc")), "JMX 控制台启动失败", "\"abc\"");
        assertContains(notStarted(consoleOnPort("99999")), "JMX 控制台启动失败", "99999");
    }

    @Test
    void 非Web的主项目运行完后能退出(@TempDir Path temp) throws Exception {
        Path output = temp.resolve("output.txt");
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8",
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")), TestApp.class.getName()));
        command.addAll(List.of(console()));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        boolean exited = process.waitFor(30, TimeUnit.SECONDS);
        process.destroyForcibly().waitFor();
        String log = Files.readString(output);
        assertTrue(exited, "主项目没有退出：\n" + log);
        assertContains(log, "JMX 控制台已启动", "main 结束");
        assertEquals(0, process.exitValue());
    }

    @Test
    void jar的内容() throws Exception {
        File file = new File(JmxConsoleLifecycle.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(file.isFile(), "应该测试打好的 jar，而不是 " + file);
        try (JarFile jar = new JarFile(file)) {
            List<String> names = jar.stream().map(e -> e.getName()).filter(n -> !n.endsWith("/")).toList();
            assertTrue(names.contains("com/liangwj/spring/jmxConsole/shaded/gson/Gson.class"));
            for (String name : names) {
                assertTrue(name.startsWith("com/liangwj/spring/jmxConsole/") || name.startsWith("META-INF/") || name.startsWith("jmx-console-ui/"),
                        "不应该出现在 jar 中：" + name);
            }
            assertTrue(names.contains("META-INF/spring-configuration-metadata.json"));
        }
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.google.gson.Gson"));
    }
}
