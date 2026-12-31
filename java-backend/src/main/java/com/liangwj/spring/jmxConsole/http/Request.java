package com.liangwj.spring.jmxConsole.http;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonParseException;
import com.liangwj.spring.jmxConsole.json.Json;
import com.sun.net.httpserver.HttpExchange;

/** 一次请求 */
public class Request {

    static final int MAX_BODY = 1024 * 1024;

    private final HttpExchange exchange;
    private Map<String, String> pathVariables = Map.of();
    private Map<String, List<String>> query;
    private String user;

    Request(HttpExchange exchange) {
        this.exchange = exchange;
    }

    void matched(Map<String, String> variables, String currentUser) {
        this.pathVariables = variables;
        this.user = currentUser;
    }

    /** 当前用户，公开接口中为 null */
    public String user() {
        return user;
    }

    /** 请求来源的 IP */
    public String remoteAddress() {
        return exchange.getRemoteAddress().getAddress().getHostAddress();
    }

    public String pathVariable(String name) {
        return pathVariables.get(name);
    }

    /** 必填的查询参数 */
    public String param(String name) {
        List<String> values = params(name);
        if (values.isEmpty()) throw new ApiException(400, "BAD_REQUEST", "缺少参数：" + name);
        return values.get(0);
    }

    /** 可重复的查询参数，没有时为空列表 */
    public List<String> params(String name) {
        if (query == null) query = parseQuery(exchange.getRequestURI().getRawQuery());
        return query.getOrDefault(name, List.of());
    }

    private static Map<String, List<String>> parseQuery(String raw) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (raw == null) return result;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String name = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            result.computeIfAbsent(decode(name), k -> new ArrayList<>()).add(decode(value));
        }
        return result;
    }

    private static String decode(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "BAD_REQUEST", "查询参数的编码不正确");
        }
    }

    /** 把 JSON 请求体读为指定的类型 */
    public <T> T body(Class<T> type) throws IOException {
        // 多读一个字节，用来判断是否超过上限
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (bytes.length > MAX_BODY) throw new ApiException(413, "PAYLOAD_TOO_LARGE", "请求内容超过 1 MB");
        T value;
        try {
            value = Json.read(new String(bytes, StandardCharsets.UTF_8), type);
        } catch (JsonParseException e) {
            throw new ApiException(400, "BAD_REQUEST", "请求内容不是正确的 JSON");
        }
        if (value == null) throw new ApiException(400, "BAD_REQUEST", "请求内容为空");
        return value;
    }

    boolean isJson() {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        return type != null && type.split(";", 2)[0].trim().equalsIgnoreCase("application/json");
    }

    /** 没有时返回 null */
    public String cookie(String name) {
        for (String header : exchange.getRequestHeaders().getOrDefault("Cookie", List.of())) {
            for (String item : header.split(";")) {
                String[] pair = item.trim().split("=", 2);
                if (pair.length == 2 && pair[0].equals(name)) return pair[1];
            }
        }
        return null;
    }

    /** 设置返回的 Cookie，浏览器关闭后失效 */
    public void setCookie(String name, String value) {
        exchange.getResponseHeaders().add("Set-Cookie", name + "=" + value + "; Path=/; HttpOnly; SameSite=Strict");
    }

    public void removeCookie(String name) {
        exchange.getResponseHeaders().add("Set-Cookie", name + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict");
    }
}
