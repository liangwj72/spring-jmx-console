package com.liangwj.spring.jmxConsole.security;

import static org.junit.jupiter.api.Assertions.*;
import static com.liangwj.spring.jmxConsole.security.LoginLimiter.Outcome.*;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.liangwj.spring.jmxConsole.TestClock;

class LoginLimiterTest {

    private final TestClock clock = new TestClock();
    private final LoginLimiter limiter = new LoginLimiter(clock);

    private LoginLimiter.Result attempt(String source, boolean ok) {
        return limiter.attempt(source, () -> ok);
    }

    @Test
    void 第五次失败后锁定三十秒() {
        for (int i = 0; i < 4; i++) assertEquals(FAILED, attempt("a", false).outcome());
        assertEquals(new LoginLimiter.Result(LOCKED, 30), attempt("a", false));
        clock.forward(Duration.ofMillis(10_500));
        // 锁定期间密码正确也拒绝，剩余秒数向上取整
        assertEquals(new LoginLimiter.Result(LOCKED, 20), attempt("a", true));
        assertEquals(OK, attempt("b", true).outcome());
        clock.forward(Duration.ofMillis(19_500));
        assertEquals(OK, attempt("a", true).outcome());
    }

    @Test
    void 登录成功后重新计数() {
        for (int i = 0; i < 4; i++) attempt("a", false);
        attempt("a", true);
        for (int i = 0; i < 4; i++) assertEquals(FAILED, attempt("a", false).outcome());
    }

    @Test
    void 记录的来源有上限() {
        for (int i = 0; i < LoginLimiter.MAX_SOURCES + 50; i++) attempt("ip" + i, false);
        assertEquals(LoginLimiter.MAX_SOURCES, limiter.size());
    }
}
