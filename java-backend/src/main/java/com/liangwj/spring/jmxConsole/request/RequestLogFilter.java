package com.liangwj.spring.jmxConsole.request;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.liangwj.spring.jmxConsole.request.RequestRecorder.Started;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 记录主项目的接口调用。只处理 REQUEST 类型的分发，异步请求在完成时记录。
 * 不用 ServletRequestListener：Jetty 和 Undertow 会多次通知同一个请求结束，状态码也不正确
 */
public class RequestLogFilter implements Filter {

    private final RequestRecorder recorder;

    public RequestLogFilter(RequestRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void init(FilterConfig config) {
        recorder.installed();
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        Call call = begin(request, response);
        if (call == null) {
            chain.doFilter(request, response);
            return;
        }
        boolean thrown = true;
        try {
            chain.doFilter(request, response);
            thrown = false;
        } finally {
            call.returned(request, thrown);
        }
    }

    private Call begin(ServletRequest request, ServletResponse response) {
        if (!recorder.isActive()) return null;
        try {
            if (!(request instanceof HttpServletRequest http) || !(response instanceof HttpServletResponse httpResponse)) return null;
            Started started = recorder.begin(http.getMethod(), http.getContextPath(), http.getRequestURI(), http.getQueryString());
            return started == null ? null : new Call(started, httpResponse);
        } catch (RuntimeException | LinkageError e) {
            recorder.failed(e);
            return null;
        }
    }

    private class Call implements AsyncListener {

        private final Started started;
        private final HttpServletResponse response;
        /** Tomcat 在异步请求超时时可能触发两次 onComplete */
        private final AtomicBoolean recorded = new AtomicBoolean();

        Call(Started started, HttpServletResponse response) {
            this.started = started;
            this.response = response;
        }

        /** 过滤器链已返回。这里不能抛出异常，否则会盖住主项目的异常 */
        void returned(ServletRequest request, boolean thrown) {
            try {
                if (request.isAsyncStarted()) {
                    request.getAsyncContext().addListener(this);
                    return;
                }
            } catch (IllegalStateException e) {
                // 异步处理刚好在此时完成，按普通请求记录
            } catch (RuntimeException | LinkageError e) {
                recorder.failed(e);
            }
            record(thrown);
        }

        private void record(boolean thrown) {
            if (!recorded.compareAndSet(false, true)) return;
            try {
                // 抛出异常时容器还没有设置状态码。已经开始返回内容的，状态码不会再变
                recorder.end(started, thrown && !response.isCommitted() ? 500 : response.getStatus());
            } catch (RuntimeException | LinkageError e) {
                recorder.failed(e);
            }
        }

        @Override
        public void onComplete(AsyncEvent event) {
            record(false);
        }

        @Override
        public void onTimeout(AsyncEvent event) {
            // 之后还会触发 onComplete
        }

        @Override
        public void onError(AsyncEvent event) {
            // 之后还会触发 onComplete
        }

        @Override
        public void onStartAsync(AsyncEvent event) {
            // 再次开始异步处理时，容器会清除原来的监听器
            try {
                event.getAsyncContext().addListener(this);
            } catch (RuntimeException e) {
                recorder.failed(e);
            }
        }
    }
}
