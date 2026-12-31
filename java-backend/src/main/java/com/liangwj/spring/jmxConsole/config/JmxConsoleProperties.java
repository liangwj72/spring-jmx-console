package com.liangwj.spring.jmxConsole.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * 控制台的配置项。
 * 注解只用于生成 IDE 提示，不注册为 Bean：由 Spring 绑定时，配置写错会让主项目启动失败。
 */
@ConfigurationProperties(JmxConsoleProperties.PREFIX)
public class JmxConsoleProperties {

    public static final String PREFIX = "spring-jmx-console";

    /** 控制台的端口，不配置则不启动。0 表示随机端口 */
    private Integer port;
    /** 监听地址，默认所有 IP。只允许本机访问时设置为 127.0.0.1 */
    private String address = "0.0.0.0";
    /** 登录账号 */
    private String username = "admin";
    /** 登录密码，不配置则不启动 */
    private String password;
    /** 只读模式：禁止修改属性、调用操作和清空记录 */
    private boolean readOnly;
    /** 接口记录 */
    private final RequestLog requestLog = new RequestLog();

    public static JmxConsoleProperties load(Environment environment) {
        return Binder.get(environment).bind(PREFIX, Bindable.of(JmxConsoleProperties.class)).orElseGet(JmxConsoleProperties::new);
    }

    public Integer getPort() {
        return port;
    }

    public void setPort(Integer port) {
        this.port = port;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public void setReadOnly(boolean readOnly) {
        this.readOnly = readOnly;
    }

    public RequestLog getRequestLog() {
        return requestLog;
    }

    public static class RequestLog {

        /** 是否记录主项目的接口调用，只支持 Servlet 类型的 Web 项目 */
        private boolean enabled = true;
        /** 最多保留的记录数，1 到 10000 */
        private int maxSize = 1000;
        /** 不记录的地址，不含 context path，例如 /actuator/** */
        private List<String> exclude = new ArrayList<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getMaxSize() {
            return maxSize;
        }

        public void setMaxSize(int maxSize) {
            this.maxSize = maxSize;
        }

        public List<String> getExclude() {
            return exclude;
        }

        public void setExclude(List<String> exclude) {
            this.exclude = exclude;
        }
    }
}
