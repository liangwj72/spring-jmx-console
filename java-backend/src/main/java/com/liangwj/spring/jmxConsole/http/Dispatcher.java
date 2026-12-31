package com.liangwj.spring.jmxConsole.http;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.json.Json;
import com.liangwj.spring.jmxConsole.json.OmitNull;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

/** 所有请求的入口：检查登录、只读和内容类型，调用对应的接口，统一写出结果和错误 */
public class Dispatcher implements HttpHandler {

    private static final Log log = LogFactory.getLog(Dispatcher.class);

    record ErrorBody(String code, String message, @JsonAdapter(value = OmitNull.class, nullSafe = false) Long retryAfter) {
    }

    private record Response(int status, Content content) {
    }

    private final Router router;
    private final Authenticator authenticator;
    private final boolean readOnly;
    private final StaticFiles staticFiles;

    public Dispatcher(Router router, Authenticator authenticator, boolean readOnly, StaticFiles staticFiles) {
        this.router = router;
        this.authenticator = authenticator;
        this.readOnly = readOnly;
        this.staticFiles = staticFiles;
    }

    @Override
    public void handle(HttpExchange exchange) {
        try (exchange) {
            write(exchange, respond(exchange));
        } catch (IOException e) {
            // 浏览器提前断开，属于正常情况
            log.debug("写出返回内容失败", e);
        }
    }

    private Response respond(HttpExchange exchange) {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path == null) throw new ApiException(404, "NOT_FOUND", "地址不正确");
            if (path.equals("/api") || path.startsWith("/api/")) return api(exchange, path);
            return file(exchange, path);
        } catch (ApiException e) {
            return json(e.status(), new ErrorBody(e.code(), e.getMessage(), e.retryAfter()));
        } catch (Exception | LinkageError | StackOverflowError e) {
            log.error("JMX 控制台处理请求出错：" + exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath(), e);
            return json(500, new ErrorBody("INTERNAL_ERROR", "控制台内部错误，详情见主项目日志", null));
        }
    }

    private Response api(HttpExchange exchange, String path) throws Exception {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        Router.Match match = router.find(exchange.getRequestMethod(), path);
        Access access = match.route().access();
        Request request = new Request(exchange);
        String user = null;
        if (access != Access.PUBLIC) {
            user = authenticator.authenticate(request);
            if (user == null) throw new ApiException(401, "UNAUTHORIZED", "没有登录或登录已过期");
        }
        if (access == Access.WRITE && readOnly) throw new ApiException(403, "READ_ONLY", "控制台处于只读模式");
        // 其他网站的页面不能跨站发送这种类型的请求
        if (!exchange.getRequestMethod().equals("GET") && !request.isJson()) {
            throw new ApiException(415, "UNSUPPORTED_MEDIA_TYPE", "Content-Type 必须是 application/json");
        }
        request.matched(match.variables(), user);

        Object result = match.route().handler().handle(request);
        if (result == null) return new Response(204, null);
        if (result instanceof Content content) return new Response(200, content);
        return json(200, result);
    }

    private Response file(HttpExchange exchange, String path) throws IOException {
        String method = exchange.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw new ApiException(405, "METHOD_NOT_ALLOWED", "不支持的请求方法：" + method);
        }
        Content content = staticFiles.read(path);
        // assets 下的文件名带有内容哈希，内容不会变化
        exchange.getResponseHeaders().set("Cache-Control", path.startsWith("/assets/") ? "public, max-age=31536000, immutable" : "no-cache");
        return new Response(200, content);
    }

    private static Response json(int status, Object body) {
        return new Response(status, new Content("application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8)));
    }

    private static void write(HttpExchange exchange, Response response) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Frame-Options", "DENY");
        headers.set("Referrer-Policy", "no-referrer");
        Content content = response.content();
        if (content == null) {
            exchange.sendResponseHeaders(response.status(), -1);
            return;
        }
        headers.set("Content-Type", content.type());
        byte[] body = content.body();
        boolean head = exchange.getRequestMethod().equals("HEAD");
        if (head) headers.set("Content-Length", String.valueOf(body.length));
        // HttpServer 中 0 表示长度未知，-1 才表示没有内容
        exchange.sendResponseHeaders(response.status(), head || body.length == 0 ? -1 : body.length);
        if (!head && body.length > 0) exchange.getResponseBody().write(body);
    }
}
