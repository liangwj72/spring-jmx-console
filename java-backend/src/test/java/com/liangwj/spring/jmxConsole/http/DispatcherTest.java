package com.liangwj.spring.jmxConsole.http;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 用真实的 HTTP 请求测试路由、检查顺序和错误格式 */
class DispatcherTest {

    record Form(String name) {
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private final AtomicInteger writes = new AtomicInteger();
    private ConsoleServer server;

    @BeforeEach
    void start() throws Exception {
        server = start(false);
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private ConsoleServer start(boolean readOnly) throws Exception {
        Router router = new Router()
                .add("GET", "/api/public", Access.PUBLIC, r -> Map.of("ok", true))
                .add("GET", "/api/items/{id}", Access.READ, r -> Map.of("id", r.pathVariable("id"), "user", r.user()))
                .add("GET", "/api/items/fixed", Access.READ, r -> Map.of("fixed", true))
                .add("GET", "/api/query", Access.READ, r -> Map.of("name", r.param("name"), "all", r.params("s")))
                .add("GET", "/api/text", Access.READ, r -> new Content("text/plain; charset=utf-8", "堆栈".getBytes(StandardCharsets.UTF_8)))
                .add("GET", "/api/fail", Access.READ, r -> {
                    throw new IllegalStateException("测试用的异常，内含秘密");
                })
                .add("POST", "/api/subscribe", Access.READ, r -> r.body(Form.class))
                .add("POST", "/api/write", Access.WRITE, r -> {
                    writes.incrementAndGet();
                    return null;
                });
        ConsoleServer s = ConsoleServer.bind("127.0.0.1", 0);
        s.start(new Dispatcher(router, r -> r.cookie("T"), readOnly, new StaticFiles("test-ui")));
        return s;
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(request(path).header("Cookie", "a=b; T=admin"));
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return send(request(path).header("Cookie", "T=admin").header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private static void assertError(int status, String code, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.body());
        assertTrue(response.body().startsWith("{\"code\":\"" + code + "\",\"message\":\""), response.body());
        assertFalse(response.body().contains("retryAfter"), response.body());
    }

    @Test
    void 登录检查() throws Exception {
        assertEquals("{\"ok\":true}", send(request("/api/public")).body());
        assertError(401, "UNAUTHORIZED", send(request("/api/items/1")));
        assertEquals(200, get("/api/items/1").statusCode());
    }

    @Test
    void 路径变量和查询参数() throws Exception {
        assertTrue(get("/api/items/%E4%B8%AD").body().contains("\"id\":\"中\""));
        assertEquals("{\"fixed\":true}", get("/api/items/fixed").body());
        String body = get("/api/query?name=java.lang%3Atype%3DMemory%2Cx%3D%26&s=a&s=b+c").body();
        assertTrue(body.contains("\"name\":\"java.lang:type=Memory,x=&\""), body);
        assertTrue(body.contains("\"all\":[\"a\",\"b c\"]"), body);
        assertError(400, "BAD_REQUEST", get("/api/query"));
    }

    @Test
    void 找不到接口和方法不支持() throws Exception {
        assertError(404, "NOT_FOUND", get("/api/none"));
        assertError(404, "NOT_FOUND", get("/api"));
        assertError(405, "METHOD_NOT_ALLOWED", get("/api/write"));
    }

    @Test
    void 接口异常不泄露内容() throws Exception {
        HttpResponse<String> response = get("/api/fail");
        assertError(500, "INTERNAL_ERROR", response);
        assertFalse(response.body().contains("秘密"));
    }

    @Test
    void 只接受JSON() throws Exception {
        assertError(415, "UNSUPPORTED_MEDIA_TYPE", send(request("/api/write").header("Cookie", "T=admin")
                .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString("{}"))));
        assertError(415, "UNSUPPORTED_MEDIA_TYPE", send(request("/api/write").header("Cookie", "T=admin")
                .POST(HttpRequest.BodyPublishers.noBody())));
        assertEquals(0, writes.get());
        assertEquals(204, post("/api/write", "").statusCode());
        assertEquals(1, writes.get());
    }

    @Test
    void 请求体() throws Exception {
        assertEquals("{\"name\":\"中文\"}", post("/api/subscribe", "{\"name\":\"中文\"}").body());
        assertError(400, "BAD_REQUEST", post("/api/subscribe", "{"));
        assertError(400, "BAD_REQUEST", post("/api/subscribe", ""));
        assertError(413, "PAYLOAD_TOO_LARGE", post("/api/subscribe", "{\"name\":\"" + "a".repeat(Request.MAX_BODY) + "\"}"));
    }

    @Test
    void 只读模式禁止修改_但允许订阅() throws Exception {
        server.stop();
        server = start(true);
        assertError(403, "READ_ONLY", post("/api/write", "{}"));
        assertEquals(0, writes.get());
        assertEquals(200, post("/api/subscribe", "{\"name\":\"x\"}").statusCode());
        // 没有登录时先提示登录
        assertError(401, "UNAUTHORIZED", send(request("/api/write").POST(HttpRequest.BodyPublishers.noBody())));
    }

    @Test
    void 文本内容() throws Exception {
        HttpResponse<String> response = get("/api/text");
        assertEquals("堆栈", response.body());
        assertEquals("text/plain; charset=utf-8", response.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElseThrow());
    }

    @Test
    void 静态文件() throws Exception {
        assertEquals("<h1>首页</h1>\n", send(request("/")).body());
        HttpResponse<String> js = send(request("/assets/a.js"));
        assertTrue(js.headers().firstValue("Cache-Control").orElseThrow().contains("immutable"));
        HttpResponse<String> head = send(request("/").method("HEAD", HttpRequest.BodyPublishers.noBody()));
        assertEquals(200, head.statusCode());
        assertEquals("", head.body());
        for (String path : new String[] { "/none.js", "/assets", "/assets/", "/%2e%2e/secret.json", "/assets/%2e%2e/%2e%2e/secret.json", "/index.html%00.js" }) {
            assertError(404, "NOT_FOUND", send(request(path)));
        }
        assertError(405, "METHOD_NOT_ALLOWED", send(request("/").POST(HttpRequest.BodyPublishers.noBody())));
        // HttpClient 可能会整理地址，用 Socket 原样发送
        try (Socket socket = new Socket("127.0.0.1", server.port())) {
            socket.getOutputStream().write("GET /../secret.json HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            InputStream in = socket.getInputStream();
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.startsWith("HTTP/1.1 404"), text);
        }
    }

    @Test
    void 没有打包前端时首页说明原因() throws Exception {
        assertTrue(new String(new StaticFiles("not-exist").read("/").body(), StandardCharsets.UTF_8).contains("没有打包前端"));
    }
}
