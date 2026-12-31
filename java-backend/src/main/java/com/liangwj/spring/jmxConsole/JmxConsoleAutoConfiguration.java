package com.liangwj.spring.jmxConsole;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

import com.liangwj.spring.jmxConsole.request.RequestLogFilter;
import com.liangwj.spring.jmxConsole.request.RequestRecorder;

import jakarta.servlet.DispatcherType;

/** 自动配置。配置的读取和检查都推迟到控制台启动时进行，出错也不会影响主项目 */
@AutoConfiguration
public class JmxConsoleAutoConfiguration {

    @Bean
    RequestRecorder springJmxConsoleRequestRecorder() {
        return new RequestRecorder();
    }

    @Bean
    JmxConsoleLifecycle springJmxConsoleLifecycle(Environment environment, RequestRecorder springJmxConsoleRequestRecorder) {
        return new JmxConsoleLifecycle(environment, springJmxConsoleRequestRecorder);
    }

    /** 单独一个类：主项目中没有 Servlet 时不会加载它 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class RequestLogConfiguration {

        /** 总是注册，控制台没有启动或关闭了接口记录时只放行 */
        @Bean
        FilterRegistrationBean<RequestLogFilter> springJmxConsoleRequestLogFilter(RequestRecorder springJmxConsoleRequestRecorder) {
            FilterRegistrationBean<RequestLogFilter> bean = new FilterRegistrationBean<>(new RequestLogFilter(springJmxConsoleRequestRecorder));
            bean.setName("springJmxConsoleRequestLogFilter");
            bean.setDispatcherTypes(DispatcherType.REQUEST);
            // 放在最外层，才能记录被其他过滤器拒绝的请求
            bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return bean;
        }
    }
}
