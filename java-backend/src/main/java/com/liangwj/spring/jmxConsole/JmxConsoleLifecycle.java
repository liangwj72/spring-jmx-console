package com.liangwj.spring.jmxConsole;

import java.lang.management.ManagementFactory;
import java.time.Clock;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.management.MBeanServer;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.env.Environment;
import org.springframework.util.AntPathMatcher;

import com.liangwj.spring.jmxConsole.api.JvmApi;
import com.liangwj.spring.jmxConsole.api.MBeanApi;
import com.liangwj.spring.jmxConsole.api.RequestApi;
import com.liangwj.spring.jmxConsole.api.SessionApi;
import com.liangwj.spring.jmxConsole.config.JmxConsoleProperties;
import com.liangwj.spring.jmxConsole.http.ConsoleServer;
import com.liangwj.spring.jmxConsole.http.Dispatcher;
import com.liangwj.spring.jmxConsole.http.Router;
import com.liangwj.spring.jmxConsole.http.StaticFiles;
import com.liangwj.spring.jmxConsole.jvm.JvmService;
import com.liangwj.spring.jmxConsole.jvm.MetricSampler;
import com.liangwj.spring.jmxConsole.jvm.ThreadService;
import com.liangwj.spring.jmxConsole.mbean.MBeanService;
import com.liangwj.spring.jmxConsole.mbean.NotificationService;
import com.liangwj.spring.jmxConsole.request.RequestBuffer;
import com.liangwj.spring.jmxConsole.request.RequestRecorder;
import com.liangwj.spring.jmxConsole.security.LoginLimiter;
import com.liangwj.spring.jmxConsole.security.SessionStore;

/** 随主项目启动和停止控制台。任何异常都在这里拦住，只记日志，不能让主项目启动失败 */
public class JmxConsoleLifecycle implements SmartLifecycle {

    private static final Log log = LogFactory.getLog(JmxConsoleLifecycle.class);
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_REQUEST_LOG_SIZE = 10_000;
    private static final Pattern UNRESOLVED = Pattern.compile("\\$\\{[^}]*}");

    private final Environment environment;
    private final RequestRecorder requestRecorder;
    private volatile ConsoleServer server;
    private volatile NotificationService notifications;
    private volatile MetricSampler sampler;

    JmxConsoleLifecycle(Environment environment, RequestRecorder requestRecorder) {
        this.environment = environment;
        this.requestRecorder = requestRecorder;
    }

    @Override
    public void start() {
        try {
            startConsole();
        } catch (Exception | LinkageError e) {
            // LinkageError：例如用 jlink 裁剪过的 JRE 没有 jdk.httpserver 模块
            log.error("JMX 控制台启动失败，主项目不受影响：" + e.getMessage() + "；原因：" + NestedExceptionUtils.getMostSpecificCause(e));
            log.debug("JMX 控制台启动失败的详细信息", e);
        }
    }

    private void startConsole() throws Exception {
        JmxConsoleProperties properties = JmxConsoleProperties.load(environment);
        if (properties.getPort() == null) {
            log.info("JMX 控制台没有启动：没有配置 spring-jmx-console.port");
            return;
        }
        String password = properties.getPassword();
        if (password == null || password.isBlank()) {
            log.warn("JMX 控制台没有启动：没有配置密码 spring-jmx-console.password");
            return;
        }
        // 环境变量没有设置时，Binder 不报错，而是保留占位符原文，等于使用一个公开的密码
        Matcher unresolved = UNRESOLVED.matcher(password);
        if (unresolved.find()) {
            log.warn("JMX 控制台没有启动：没有配置密码，spring-jmx-console.password 引用的变量不存在：" + unresolved.group());
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            log.warn("JMX 控制台的密码少于 " + MIN_PASSWORD_LENGTH + " 位，能访问该端口的人可以操作任意 MBean，请使用更强的密码");
        }

        // 先占用端口：端口配置为 0 时，之后才知道实际端口
        ConsoleServer started = ConsoleServer.bind(properties.getAddress(), properties.getPort());
        try {
            Clock clock = Clock.systemUTC();
            JmxConsoleProperties.RequestLog requestLog = properties.getRequestLog();
            String requestLogUnavailable = requestLogUnavailable(requestLog);
            SessionApi sessionApi = new SessionApi(properties, environment, started.port(), new SessionStore(clock), new LoginLimiter(clock),
                    requestLogUnavailable);
            Router router = new Router();
            sessionApi.register(router);
            // 不使用 Spring 的 MBeanServer，它默认不存在
            MBeanServer mbeanServer = ManagementFactory.getPlatformMBeanServer();
            MBeanService mbeans = new MBeanService(mbeanServer);
            notifications = new NotificationService(mbeanServer, mbeans, clock);
            new MBeanApi(mbeans, notifications).register(router);
            sampler = new MetricSampler(clock);
            new JvmApi(new JvmService(), new ThreadService(clock), sampler).register(router);
            RequestBuffer requests = new RequestBuffer(requestLogSize(requestLog), clock);
            new RequestApi(requests, requestLogUnavailable).register(router);
            Predicate<String> exclude = exclude(requestLog.getExclude());
            started.start(new Dispatcher(router, sessionApi, properties.isReadOnly(), new StaticFiles()));
            sampler.start();
            if (requestLogUnavailable == null) requestRecorder.start(requests, exclude);
        } catch (Exception | LinkageError e) {
            started.stop();
            throw e;
        }
        server = started;
        log.info("JMX 控制台已启动，监听 " + properties.getAddress() + ":" + started.port() + (properties.isReadOnly() ? "，只读模式" : ""));
    }

    /** 接口记录不可用的原因，可用时为 null */
    private String requestLogUnavailable(JmxConsoleProperties.RequestLog requestLog) {
        if (!requestLog.isEnabled()) return "配置中已关闭接口记录（" + JmxConsoleProperties.PREFIX + ".request-log.enabled=false）";
        if (!requestRecorder.isInstalled()) return "主项目不是 Servlet 类型的 Web 项目";
        return null;
    }

    private static int requestLogSize(JmxConsoleProperties.RequestLog requestLog) {
        int size = Math.max(1, Math.min(requestLog.getMaxSize(), MAX_REQUEST_LOG_SIZE));
        if (size != requestLog.getMaxSize()) {
            log.warn(JmxConsoleProperties.PREFIX + ".request-log.max-size 应该在 1 到 " + MAX_REQUEST_LOG_SIZE + " 之间，已改为 " + size);
        }
        return size;
    }

    private static Predicate<String> exclude(List<String> patterns) {
        AntPathMatcher matcher = new AntPathMatcher();
        List<String> all = patterns.stream().map(String::trim).filter(p -> !p.isEmpty()).map(p -> p.startsWith("/") ? p : "/" + p).toList();
        return path -> {
            for (String pattern : all) {
                if (matcher.match(pattern, path)) return true;
            }
            return false;
        };
    }

    @Override
    public void stop() {
        requestRecorder.stop();
        ConsoleServer running = server;
        server = null;
        if (running == null) return;
        try {
            running.stop();
            notifications.close();
            sampler.stop();
        } catch (RuntimeException e) {
            log.warn("停止 JMX 控制台时出错：" + e);
        }
    }

    @Override
    public boolean isRunning() {
        return server != null;
    }

    /** 实际监听的端口，没有启动时为 -1 */
    public int getPort() {
        ConsoleServer running = server;
        return running == null ? -1 : running.port();
    }
}
