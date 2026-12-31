package com.liangwj.spring.jmxConsole.jvm;

import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.liangwj.spring.jmxConsole.jvm.JvmInfo.DeadlockedThread;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.ThreadDetail;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.ThreadList;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.ThreadSummary;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.WaitingFor;

/** 线程列表、详情、死锁和堆栈。不包含虚拟线程 */
public class ThreadService {

    /** 导出内容的上限。中文占 3 个字节，但堆栈中几乎都是英文，按字符数估算 */
    private static final int MAX_DUMP = 5 * 1024 * 1024;

    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final Clock clock;

    public ThreadService(Clock clock) {
        this.clock = clock;
    }

    public ThreadList list() {
        List<ThreadSummary> result = new ArrayList<>();
        // 时间和 CPU 时间要尽量同时读取，前端用两次的差值计算使用率
        ThreadInfo[] infos = threads.getThreadInfo(threads.getAllThreadIds());
        long time = clock.millis();
        for (ThreadInfo t : infos) {
            // 刚刚结束的线程为 null
            if (t != null) result.add(new ThreadSummary(t.getThreadId(), t.getThreadName(), t.getThreadState().name(), t.isDaemon(), cpuMs(t.getThreadId())));
        }
        return new ThreadList(time, threads.getPeakThreadCount(), result);
    }

    private Double cpuMs(long id) {
        if (!threads.isThreadCpuTimeSupported() || !threads.isThreadCpuTimeEnabled()) return null;
        long nanos = threads.getThreadCpuTime(id);
        return nanos < 0 ? null : (Double) (nanos / 1_000_000.0);
    }

    /** 不存在或已结束时返回 null */
    public ThreadDetail detail(long id) {
        if (id <= 0) return null;
        ThreadInfo t = threads.getThreadInfo(new long[] { id }, threads.isObjectMonitorUsageSupported(), threads.isSynchronizerUsageSupported())[0];
        if (t == null) return null;
        LockInfo lock = t.getLockInfo();
        boolean owned = t.getLockOwnerId() >= 0;
        List<String> held = new ArrayList<>();
        for (MonitorInfo m : t.getLockedMonitors()) if (!held.contains(m.toString())) held.add(m.toString());
        for (LockInfo l : t.getLockedSynchronizers()) held.add(l.toString());
        return new ThreadDetail(id, t.getThreadName(), t.getThreadState().name(), t.isDaemon(), cpuMs(id), clock.millis(), t.getBlockedCount(), t.getWaitedCount(),
                lock == null ? null : new WaitingFor(lock.toString(), owned ? t.getLockOwnerId() : null, owned ? t.getLockOwnerName() : null),
                held, stack(t, ""));
    }

    private static String stack(ThreadInfo t, String indent) {
        StringBuilder out = new StringBuilder();
        StackTraceElement[] frames = t.getStackTrace();
        for (int i = 0; i < frames.length; i++) {
            String frame = frames[i].toString();
            // JMX 返回的栈帧会带上 ClassLoader 的名字，对普通应用没有意义
            line(out, indent, "at " + (frame.startsWith("app//") ? frame.substring(5) : frame));
            if (i == 0 && t.getLockInfo() != null) line(out, indent, "    - 等待锁 <" + t.getLockInfo() + ">");
            for (MonitorInfo m : t.getLockedMonitors()) {
                if (m.getLockedStackDepth() == i) line(out, indent, "    - 已持有 <" + m + ">");
            }
        }
        return out.toString();
    }

    private static void line(StringBuilder out, String indent, String text) {
        if (!out.isEmpty()) out.append('\n');
        out.append(indent).append(text);
    }

    // ---------- 死锁 ----------

    /** 每组是一个死锁环，按等待关系排列 */
    public List<List<DeadlockedThread>> deadlocks() {
        long[] ids = threads.isSynchronizerUsageSupported() ? threads.findDeadlockedThreads() : threads.findMonitorDeadlockedThreads();
        if (ids == null) return List.of();
        Map<Long, ThreadInfo> infos = new LinkedHashMap<>();
        for (ThreadInfo t : threads.getThreadInfo(ids)) if (t != null) infos.put(t.getThreadId(), t);

        List<List<DeadlockedThread>> result = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (Long start : infos.keySet()) {
            List<Long> path = new ArrayList<>();
            Long id = start;
            while (infos.containsKey(id) && visited.add(id)) {
                path.add(id);
                id = infos.get(id).getLockOwnerId();
            }
            // 走回这次路径中的某个线程才是环，走到以前访问过的线程只是在等待环
            int from = path.indexOf(id);
            if (from < 0) continue;
            result.add(path.subList(from, path.size()).stream().map(infos::get)
                    .map(t -> new DeadlockedThread(t.getThreadId(), t.getThreadName(), String.valueOf(t.getLockInfo()))).toList());
        }
        return result;
    }

    // ---------- 导出 ----------

    public String dump() {
        ThreadInfo[] infos = threads.dumpAllThreads(threads.isObjectMonitorUsageSupported(), threads.isSynchronizerUsageSupported());
        StringBuilder out = new StringBuilder();
        out.append(LocalDateTime.now(clock.withZone(ZoneId.systemDefault())).truncatedTo(ChronoUnit.SECONDS)).append("  ")
                .append(ManagementFactory.getRuntimeMXBean().getName()).append("  共 ").append(infos.length).append(" 个线程\n");
        int written = 0;
        for (ThreadInfo t : infos) {
            if (out.length() > MAX_DUMP) {
                out.append("\n内容超过 5 MB，还有 ").append(infos.length - written).append(" 个线程没有导出\n");
                break;
            }
            written++;
            out.append("\n\"").append(t.getThreadName()).append("\" #").append(t.getThreadId()).append(t.isDaemon() ? " daemon " : " ").append(t.getThreadState()).append('\n');
            String stack = stack(t, "    ");
            if (!stack.isEmpty()) out.append(stack).append('\n');
            for (LockInfo l : t.getLockedSynchronizers()) out.append("    已持有 <").append(l).append(">\n");
        }
        return out.toString();
    }
}
