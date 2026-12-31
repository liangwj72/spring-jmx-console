package com.liangwj.spring.jmxConsole.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.liangwj.spring.jmxConsole.TestClock;

class SessionStoreTest {

    private final TestClock clock = new TestClock();
    private final SessionStore store = new SessionStore(clock);

    @Test
    void 三十分钟无操作后失效() {
        String token = store.create("admin");
        clock.forward(Duration.ofMinutes(30));
        assertEquals("admin", store.touch(token));
        clock.forward(Duration.ofMinutes(30).plusMillis(1));
        assertNull(store.touch(token));
    }

    @Test
    void 一直有操作时满十二小时也失效() {
        String token = store.create("admin");
        for (int i = 0; i < 36; i++) {
            clock.forward(Duration.ofMinutes(20));
            assertEquals("admin", store.touch(token));
        }
        clock.forward(Duration.ofMillis(1));
        assertNull(store.touch(token));
    }

    @Test
    void 超过一百个时去掉最久没有使用的() {
        String first = store.create("admin");
        clock.forward(Duration.ofSeconds(1));
        String second = store.create("admin");
        clock.forward(Duration.ofSeconds(1));
        for (int i = 0; i < 98; i++) store.create("admin");
        clock.forward(Duration.ofSeconds(1));
        store.touch(first);
        String last = store.create("admin");
        assertNull(store.touch(second));
        assertNotNull(store.touch(first));
        assertNotNull(store.touch(last));
    }

    @Test
    void 退出后失效_令牌不重复() {
        String a = store.create("admin");
        String b = store.create("admin");
        assertNotEquals(a, b);
        store.remove(a);
        assertNull(store.touch(a));
        assertNotNull(store.touch(b));
    }
}
