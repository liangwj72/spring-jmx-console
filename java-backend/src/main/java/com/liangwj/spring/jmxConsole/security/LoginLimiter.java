package com.liangwj.spring.jmxConsole.security;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** 限制登录尝试：同一来源连续失败 5 次后，30 秒内拒绝登录 */
public class LoginLimiter {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK = Duration.ofSeconds(30);
    static final int MAX_SOURCES = 1000;

    public enum Outcome {
        OK, FAILED, LOCKED
    }

    /** @param retryAfter 还要等待的秒数，只在 LOCKED 时有意义 */
    public record Result(Outcome outcome, long retryAfter) {
    }

    private record Source(int failures, long lockedUntil) {
    }

    private final Clock clock;
    /** 按最近使用排序，超过上限时去掉最久没有使用的来源 */
    private final Map<String, Source> sources = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Source> eldest) {
            return size() > MAX_SOURCES;
        }
    };

    public LoginLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 检查和计数在同一把锁内完成，同时发出大量请求也不能多试 */
    public synchronized Result attempt(String source, BooleanSupplier check) {
        long now = clock.millis();
        Source state = sources.getOrDefault(source, new Source(0, 0));
        if (now < state.lockedUntil()) {
            return new Result(Outcome.LOCKED, (state.lockedUntil() - now + 999) / 1000);
        }
        if (check.getAsBoolean()) {
            sources.remove(source);
            return new Result(Outcome.OK, 0);
        }
        int failures = state.failures() + 1;
        if (failures < MAX_FAILURES) {
            sources.put(source, new Source(failures, 0));
            return new Result(Outcome.FAILED, 0);
        }
        sources.put(source, new Source(0, now + LOCK.toMillis()));
        return new Result(Outcome.LOCKED, LOCK.toSeconds());
    }

    synchronized int size() {
        return sources.size();
    }
}
