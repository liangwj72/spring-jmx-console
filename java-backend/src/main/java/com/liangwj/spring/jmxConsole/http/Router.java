package com.liangwj.spring.jmxConsole.http;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 路由表。路径中的 {name} 匹配一段；固定路径优先于带变量的路径，与注册顺序无关 */
public class Router {

    /** 返回对象时写为 JSON，返回 {@link Content} 时原样写出，返回 null 时状态码为 204 */
    public interface Handler {
        Object handle(Request request) throws Exception;
    }

    record Route(String method, String[] path, Access access, Handler handler) {
        boolean fixed() {
            return !String.join("/", path).contains("{");
        }
    }

    record Match(Route route, Map<String, String> variables) {
    }

    private final List<Route> routes = new ArrayList<>();

    public Router add(String method, String path, Access access, Handler handler) {
        Route route = new Route(method, path.split("/", -1), access, handler);
        if (route.fixed()) routes.add(0, route);
        else routes.add(route);
        return this;
    }

    Match find(String method, String path) {
        String[] parts = path.split("/", -1);
        boolean pathExists = false;
        for (Route route : routes) {
            Map<String, String> variables = match(route.path(), parts);
            if (variables == null) continue;
            if (route.method().equals(method)) return new Match(route, variables);
            pathExists = true;
        }
        if (pathExists) throw new ApiException(405, "METHOD_NOT_ALLOWED", "不支持的请求方法：" + method);
        throw new ApiException(404, "NOT_FOUND", "接口不存在：" + path);
    }

    private static Map<String, String> match(String[] pattern, String[] parts) {
        if (pattern.length != parts.length) return null;
        Map<String, String> variables = new HashMap<>();
        for (int i = 0; i < pattern.length; i++) {
            String p = pattern[i];
            if (p.startsWith("{") && !parts[i].isEmpty()) variables.put(p.substring(1, p.length() - 1), parts[i]);
            else if (!p.equals(parts[i])) return null;
        }
        return variables;
    }
}
