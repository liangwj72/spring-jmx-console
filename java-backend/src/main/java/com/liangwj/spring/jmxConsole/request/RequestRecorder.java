package com.liangwj.spring.jmxConsole.request;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/**
 * 连接过滤器和控制台。过滤器随主项目的 Web 容器启动，早于控制台，而控制台可能不启动，所以默认不记录。
 * 这个类不能引用 Servlet 的类，主项目中可能没有
 */
public class RequestRecorder {

    private static final Log log = LogFactory.getLog(RequestRecorder.class);
    private static final int MAX_PATH = 2048;
    private static final int MAX_METHOD = 20;

    private record Target(RequestBuffer buffer, Predicate<String> exclude) {
    }

    /** 请求开始时取得的内容。请求结束后，容器可能已经重用请求对象，不能再读取 */
    record Started(RequestBuffer buffer, long time, long nanos, String method, String path, String query) {
    }

    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean installed;
    private volatile Target target;

    void installed() {
        installed = true;
    }

    /** 过滤器是否已注册到主项目的 Web 容器 */
    public boolean isInstalled() {
        return installed;
    }

    /** exclude 判断不含 context path 的地址是否不记录 */
    public void start(RequestBuffer buffer, Predicate<String> exclude) {
        target = new Target(buffer, exclude);
    }

    public void stop() {
        target = null;
    }

    boolean isActive() {
        return target != null;
    }

    /** 不需要记录时返回 null */
    Started begin(String method, String contextPath, String uri, String query) {
        Target current = target;
        if (current == null) return null;
        String context = contextPath == null ? "" : contextPath;
        String inner = uri.startsWith(context) ? uri.substring(context.length()) : uri;
        if (current.exclude().test(cleanPath(inner))) return null;
        return new Started(current.buffer(), System.currentTimeMillis(), System.nanoTime(), method, uri, query);
    }

    void end(Started started, int status) {
        long durationMs = (System.nanoTime() - started.nanos()) / 1_000_000;
        String path = cleanPath(started.path());
        if (path.length() > MAX_PATH) path = path.substring(0, MAX_PATH) + "…";
        String method = started.method();
        if (method.length() > MAX_METHOD) method = method.substring(0, MAX_METHOD) + "…";
        started.buffer().add(started.time(), method, path, QueryParams.parse(started.query()), status, durationMs);
    }

    /** 只记一次，避免每个请求都写日志 */
    void failed(Throwable e) {
        if (warned.compareAndSet(false, true)) log.warn("记录接口调用时出错，主项目不受影响，之后不再提示", e);
    }

    /** 去掉每一段中分号后面的内容，其中的 jsessionid 等于登录凭证，然后解码 */
    static String cleanPath(String uri) {
        String path = uri;
        if (path.indexOf(';') >= 0) {
            StringBuilder kept = new StringBuilder(path.length());
            boolean skipping = false;
            for (int i = 0; i < path.length(); i++) {
                char c = path.charAt(i);
                if (c == '/') skipping = false;
                else if (c == ';') skipping = true;
                if (!skipping) kept.append(c);
            }
            path = kept.toString();
        }
        // 地址中的加号就是加号，不表示空格
        return path.indexOf('%') < 0 ? path : QueryParams.decode(path.replace("+", "%2B"));
    }
}
