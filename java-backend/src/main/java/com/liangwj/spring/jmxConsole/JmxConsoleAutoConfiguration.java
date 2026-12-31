package com.liangwj.spring.jmxConsole;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/** 自动配置。只注册一个 Bean，配置的读取和检查都推迟到它启动时进行，出错也不会影响主项目 */
@AutoConfiguration
public class JmxConsoleAutoConfiguration {

    @Bean
    JmxConsoleLifecycle springJmxConsoleLifecycle(Environment environment) {
        return new JmxConsoleLifecycle(environment);
    }
}
