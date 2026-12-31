package com.liangwj.spring.jmxConsole.jvm;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.liangwj.spring.jmxConsole.jvm.JvmInfo.MemoryArea;

class JvmServiceTest {

    private final JvmService jvm = new JvmService();
    private final ThreadService threads = new ThreadService(Clock.systemUTC());

    @Test
    void VM概要() {
        var summary = jvm.summary();
        assertEquals(ProcessHandle.current().pid(), Long.parseLong(summary.runtime().name().split("@")[0]));
        assertTrue(summary.runtime().processCpuMs() > 0);
        assertTrue(summary.os().physicalTotal() > 0);
        assertTrue(summary.classes().loaded() > 0);
        assertFalse(summary.classPath().isEmpty());
    }

    @Test
    void 内存按顺序列出_没有上限时为null() {
        List<MemoryArea> areas = jvm.memory().areas();
        assertEquals("heap", areas.get(0).id());
        int nonHeap = areas.stream().map(MemoryArea::id).toList().indexOf("nonHeap");
        for (int i = 0; i < areas.size(); i++) assertEquals(i < nonHeap ? "heap" : "nonHeap", areas.get(i).kind());
        assertTrue(areas.stream().allMatch(a -> a.max() == null || a.max() > 0));
        assertTrue(areas.stream().anyMatch(a -> a.max() == null));
    }

    @Test
    void 设置了阈值才返回() {
        MemoryPoolMXBean pool = ManagementFactory.getMemoryPoolMXBeans().stream().filter(MemoryPoolMXBean::isUsageThresholdSupported).findFirst().orElseThrow();
        assertNull(find(pool).threshold());
        pool.setUsageThreshold(1000);
        try {
            assertEquals(1000, find(pool).threshold());
        } finally {
            pool.setUsageThreshold(0);
        }
    }

    private MemoryArea find(MemoryPoolMXBean pool) {
        return jvm.memory().areas().stream().filter(a -> a.id().equals("pool:" + pool.getName())).findFirst().orElseThrow();
    }

    private static Thread start(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void waitFor(Thread thread, Thread.State state) throws InterruptedException {
        while (thread.getState() != state) Thread.sleep(5);
    }

    @Test
    @Timeout(20)
    void 线程列表和详情() throws Exception {
        Object lock = new Object();
        CountDownLatch held = new CountDownLatch(1);
        Thread owner = start("测试-持有者", () -> {
            synchronized (lock) {
                held.countDown();
                LockSupport.park();
            }
        });
        held.await();
        Thread waiter = start("测试-等待者", () -> {
            synchronized (lock) {
                held.countDown();
            }
        });
        waitFor(waiter, Thread.State.BLOCKED);
        waitFor(owner, Thread.State.WAITING);

        var summary = threads.list().threads().stream().filter(t -> t.id() == waiter.getId()).findFirst().orElseThrow();
        assertEquals("测试-等待者", summary.name());
        assertEquals("BLOCKED", summary.state());
        assertTrue(summary.daemon());
        assertNotNull(summary.cpuMs());

        var detail = threads.detail(waiter.getId());
        assertTrue(detail.waitingFor().lock().startsWith("java.lang.Object@"));
        assertEquals(owner.getId(), detail.waitingFor().ownerId());
        assertEquals("测试-持有者", detail.waitingFor().ownerName());
        assertTrue(detail.stack().startsWith("at com.liangwj."), detail.stack());
        assertTrue(detail.stack().contains("\n    - 等待锁 <" + detail.waitingFor().lock() + ">"), detail.stack());
        var ownerDetail = threads.detail(owner.getId());
        assertEquals(List.of(detail.waitingFor().lock()), ownerDetail.heldLocks());
        assertTrue(ownerDetail.stack().contains("    - 已持有 <" + detail.waitingFor().lock() + ">"));

        String dump = threads.dump();
        assertTrue(dump.contains("\n\"测试-等待者\" #" + waiter.getId() + " daemon BLOCKED\n    at "), dump);

        LockSupport.unpark(owner);
        waiter.join();
        assertNull(threads.detail(waiter.getId()));
        assertNull(threads.detail(0));
        assertNull(threads.detail(-1));
    }

    @Test
    @Timeout(20)
    void 按环分组死锁() throws Exception {
        assertEquals(List.of(), threads.deadlocks());
        // 用可以中断的锁，测试结束后能恢复
        List<Thread> two = ring(2), three = ring(3);
        for (Thread t : two) waitFor(t, Thread.State.WAITING);
        for (Thread t : three) waitFor(t, Thread.State.WAITING);
        while (threads.deadlocks().size() < 2) Thread.sleep(5);

        var groups = threads.deadlocks();
        assertEquals(List.of(2, 3), groups.stream().map(List::size).sorted().toList());
        for (var group : groups) {
            for (int i = 0; i < group.size(); i++) {
                var detail = threads.detail(group.get(i).id());
                assertEquals(group.get((i + 1) % group.size()).id(), detail.waitingFor().ownerId());
                assertEquals(group.get(i).lock(), detail.waitingFor().lock());
            }
        }
        for (Thread t : two) t.interrupt();
        for (Thread t : three) t.interrupt();
        for (Thread t : two) t.join();
        for (Thread t : three) t.join();
        assertEquals(List.of(), threads.deadlocks());
    }

    /** 每个线程持有一把锁，并等待下一个线程的锁 */
    private static List<Thread> ring(int size) {
        ReentrantLock[] locks = new ReentrantLock[size];
        for (int i = 0; i < size; i++) locks[i] = new ReentrantLock();
        CountDownLatch held = new CountDownLatch(size);
        return java.util.stream.IntStream.range(0, size).mapToObj(i -> start("环" + size + "-" + i, () -> {
            locks[i].lock();
            try {
                held.countDown();
                held.await();
                locks[(i + 1) % size].lockInterruptibly();
            } catch (InterruptedException e) {
                // 测试结束
            } finally {
                locks[i].unlock();
            }
        })).toList();
    }
}
