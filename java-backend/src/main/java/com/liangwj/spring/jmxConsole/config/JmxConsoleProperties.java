package com.liangwj.spring.jmxConsole.config;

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
}
