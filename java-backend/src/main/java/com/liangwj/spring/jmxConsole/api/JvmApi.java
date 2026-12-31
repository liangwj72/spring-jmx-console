package com.liangwj.spring.jmxConsole.api;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import com.liangwj.spring.jmxConsole.http.Access;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.http.Content;
import com.liangwj.spring.jmxConsole.http.Request;
import com.liangwj.spring.jmxConsole.http.Router;
import com.liangwj.spring.jmxConsole.jvm.JvmService;
import com.liangwj.spring.jmxConsole.jvm.MetricSampler;
import com.liangwj.spring.jmxConsole.jvm.ThreadService;

/** 概览、内存和线程 */
public class JvmApi {

    private static final Map<String, Duration> RANGES = Map.of(
            "10m", Duration.ofMinutes(10), "1h", Duration.ofHours(1), "6h", Duration.ofHours(6), "24h", Duration.ofHours(24));

    private final JvmService jvm;
    private final ThreadService threads;
    private final MetricSampler sampler;

    public JvmApi(JvmService jvm, ThreadService threads, MetricSampler sampler) {
        this.jvm = jvm;
        this.threads = threads;
        this.sampler = sampler;
    }

    public void register(Router router) {
        router.add("GET", "/api/summary", Access.READ, r -> jvm.summary());
        router.add("GET", "/api/memory", Access.READ, r -> jvm.memory());
        router.add("GET", "/api/metrics", Access.READ, this::metrics);
        router.add("GET", "/api/threads", Access.READ, r -> threads.list());
        router.add("GET", "/api/threads/deadlocks", Access.READ, r -> threads.deadlocks());
        router.add("GET", "/api/threads/dump", Access.READ,
                r -> new Content("text/plain; charset=utf-8", threads.dump().getBytes(StandardCharsets.UTF_8)));
        router.add("GET", "/api/threads/{id}", Access.READ, this::thread);
    }

    private Object metrics(Request request) {
        Duration range = RANGES.get(request.param("range"));
        if (range == null) throw new ApiException(400, "BAD_REQUEST", "不支持的时间范围");
        return sampler.query(range, request.params("series"));
    }

    private Object thread(Request request) {
        long id;
        try {
            id = Long.parseLong(request.pathVariable("id"));
        } catch (NumberFormatException e) {
            throw new ApiException(400, "BAD_REQUEST", "线程编号应该是整数");
        }
        Object detail = threads.detail(id);
        if (detail == null) throw new ApiException(404, "THREAD_NOT_FOUND", "线程不存在或已结束");
        return detail;
    }
}
