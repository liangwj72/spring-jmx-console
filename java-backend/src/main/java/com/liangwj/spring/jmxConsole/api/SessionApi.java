package com.liangwj.spring.jmxConsole.api;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.core.env.Environment;

import com.liangwj.spring.jmxConsole.config.JmxConsoleProperties;
import com.liangwj.spring.jmxConsole.http.Access;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.http.Authenticator;
import com.liangwj.spring.jmxConsole.http.Request;
import com.liangwj.spring.jmxConsole.http.Router;
import com.liangwj.spring.jmxConsole.security.LoginLimiter;
import com.liangwj.spring.jmxConsole.security.SessionStore;

/** 健康检查、登录、退出和当前会话 */
public class SessionApi implements Authenticator {

    private static final Log log = LogFactory.getLog(SessionApi.class);

    record LoginForm(String username, String password) {
    }

    /** 对应契约中的 Session */
    record SessionInfo(String user, String application, String host, long pid, boolean readOnly, boolean springJmxEnabled,
            String requestLogUnavailable) {
    }

    private final String username;
    private final String password;
    private final SessionInfo info;
    private final String cookieName;
    private final SessionStore sessions;
    private final LoginLimiter limiter;

    public SessionApi(JmxConsoleProperties properties, Environment environment, int port, SessionStore sessions, LoginLimiter limiter,
            String requestLogUnavailable) {
        this.username = properties.getUsername();
        this.password = properties.getPassword();
        this.sessions = sessions;
        this.limiter = limiter;
        String host = hostName();
        this.info = new SessionInfo(
                username,
                environment.getProperty("spring.application.name", "未命名应用"),
                host,
                ProcessHandle.current().pid(),
                properties.isReadOnly(),
                environment.getProperty("spring.jmx.enabled", Boolean.class, false),
                requestLogUnavailable);
        // Cookie 不区分端口。用 port-forward 同时连接多个 Pod 时地址都是 localhost，名字相同会互相覆盖
        this.cookieName = "JMX_CONSOLE_" + shortHash(host + ":" + port);
    }

    public void register(Router router) {
        router.add("GET", "/api/health", Access.PUBLIC, request -> Map.of("status", "UP"));
        router.add("POST", "/api/login", Access.PUBLIC, this::login);
        // 登录已过期时也能退出
        router.add("POST", "/api/logout", Access.PUBLIC, this::logout);
        router.add("GET", "/api/session", Access.READ, request -> info);
    }

    @Override
    public String authenticate(Request request) {
        String token = request.cookie(cookieName);
        return token == null ? null : sessions.touch(token);
    }

    private Object login(Request request) throws Exception {
        LoginForm form = request.body(LoginForm.class);
        if (form.username() == null || form.password() == null) throw new ApiException(400, "BAD_REQUEST", "缺少账号或密码");
        String source = request.remoteAddress();
        // 两项都比较，耗时不会透露是哪一项错误
        LoginLimiter.Result result = limiter.attempt(source, () -> same(form.username(), username) & same(form.password(), password));
        switch (result.outcome()) {
            case FAILED -> {
                log.warn("JMX 控制台登录失败，来源 " + source);
                throw new ApiException(401, "LOGIN_FAILED", "账号或密码错误");
            }
            case LOCKED -> {
                log.warn("JMX 控制台登录失败次数太多，暂时拒绝，来源 " + source);
                throw new ApiException(429, "TOO_MANY_ATTEMPTS", "登录失败次数太多", result.retryAfter());
            }
            case OK -> {
                request.setCookie(cookieName, sessions.create(username));
                log.info("JMX 控制台登录成功，用户 " + username + "，来源 " + source);
            }
        }
        return null;
    }

    private Object logout(Request request) {
        String token = request.cookie(cookieName);
        if (token != null) sessions.remove(token);
        request.removeCookie(cookieName);
        return null;
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(sha256(a), sha256(b));
    }

    private static String shortHash(String text) {
        return HexFormat.of().formatHex(sha256(text), 0, 4);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            return "未知主机";
        }
    }
}
