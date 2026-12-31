package it;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 主项目的各种接口，用于测试接口记录 */
@Configuration(proxyBeanMethods = false)
@Import(WebEndpoints.Endpoints.class)
public class WebEndpoints {

    /** 直接使用 Servlet 的异步接口，不经过 Spring MVC */
    @Bean
    ServletRegistrationBean<HttpServlet> rawAsync() {
        var bean = new ServletRegistrationBean<HttpServlet>(new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest request, HttpServletResponse response) {
                AsyncContext async = request.startAsync();
                new Thread(() -> {
                    pause(50);
                    response.setStatus(202);
                    async.complete();
                }).start();
            }
        }, "/raw-async");
        bean.setAsyncSupported(true);
        return bean;
    }

    /** 模拟安全框架的过滤器，不调用后面的接口就拒绝 */
    @Bean
    FilterRegistrationBean<Filter> denyFilter() {
        var bean = new FilterRegistrationBean<Filter>((request, response, chain) -> ((HttpServletResponse) response).sendError(403));
        bean.addUrlPatterns("/denied");
        bean.setOrder(-100);
        return bean;
    }

    static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @RestController
    static class Endpoints {

        @GetMapping("/ok")
        String ok() {
            return "ok";
        }

        @GetMapping("/slow")
        String slow() {
            pause(120);
            return "ok";
        }

        @GetMapping("/throw")
        String fail() {
            throw new IllegalStateException("演示用的异常");
        }

        @GetMapping("/conflict")
        String conflict() {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }

        @GetMapping("/committed")
        void committed(HttpServletResponse response) throws IOException {
            response.getWriter().write("a");
            response.flushBuffer();
            throw new IllegalStateException("演示用的异常");
        }

        @GetMapping("/callable")
        Callable<String> callable() {
            return () -> {
                pause(120);
                return "ok";
            };
        }

        @GetMapping("/callable-throw")
        Callable<String> callableThrow() {
            return () -> {
                throw new IllegalStateException("演示用的异常");
            };
        }

        @GetMapping("/deferred-timeout")
        DeferredResult<String> deferredTimeout() {
            return new DeferredResult<>(100L);
        }

        @PostMapping("/form")
        String form(@RequestParam Map<String, String> params) {
            return new TreeMap<>(params).toString();
        }
    }
}
