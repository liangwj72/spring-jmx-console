package com.liangwj.spring.jmxConsole.jvm;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.liangwj.spring.jmxConsole.jvm.JvmInfo.ClassInfo;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.GcInfo;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.MemoryArea;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.MemoryInfo;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.OsInfo;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.RuntimeInfo;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.Summary;
import com.liangwj.spring.jmxConsole.jvm.JvmInfo.ThreadCounts;
import com.liangwj.spring.jmxConsole.mbean.Redactor;

/** VM 概要和内存的当前值 */
public class JvmService {

    private final OsAttributes os = new OsAttributes();

    public Summary summary() {
        var classes = ManagementFactory.getClassLoadingMXBean();
        var threads = ManagementFactory.getThreadMXBean();
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        return new Summary(
                runtime(runtime),
                os(),
                new ClassInfo(classes.getLoadedClassCount(), classes.getTotalLoadedClassCount(), classes.getUnloadedClassCount(), classes.isVerbose()),
                new ThreadCounts(threads.getThreadCount(), threads.getPeakThreadCount(), threads.getDaemonThreadCount(), threads.getTotalStartedThreadCount()),
                ManagementFactory.getMemoryMXBean().getObjectPendingFinalizationCount(),
                runtime.getInputArguments().stream().map(Redactor::scan).toList(),
                paths(runtime.getClassPath()),
                paths(runtime.getLibraryPath()));
    }

    private RuntimeInfo runtime(RuntimeMXBean runtime) {
        var jit = ManagementFactory.getCompilationMXBean();
        Long cpuNanos = os.number("ProcessCpuTime");
        return new RuntimeInfo(
                runtime.getVmName() + " " + runtime.getVmVersion(),
                runtime.getVmVendor(),
                System.getProperty("java.version"),
                runtime.getName(),
                runtime.getStartTime(),
                runtime.getUptime(),
                cpuNanos == null ? null : (Long) (cpuNanos / 1_000_000),
                jit == null ? null : jit.getName(),
                jit == null || !jit.isCompilationTimeMonitoringSupported() ? null : (Long) jit.getTotalCompilationTime());
    }

    private OsInfo os() {
        var system = ManagementFactory.getOperatingSystemMXBean();
        return new OsInfo(system.getName() + " " + system.getVersion(), system.getArch(), system.getAvailableProcessors(),
                os.number("TotalMemorySize"), os.number("FreeMemorySize"), os.number("TotalSwapSpaceSize"), os.number("FreeSwapSpaceSize"),
                os.number("CommittedVirtualMemorySize"));
    }

    private static List<String> paths(String text) {
        return Arrays.stream(text.split(File.pathSeparator)).filter(s -> !s.isEmpty()).toList();
    }

    /** 依次为堆、堆的内存池、非堆、非堆的内存池 */
    public MemoryInfo memory() {
        var memory = ManagementFactory.getMemoryMXBean();
        List<MemoryArea> areas = new ArrayList<>();
        areas.add(area("heap", "堆", "heap", memory.getHeapMemoryUsage(), null, null));
        addPools(areas, MemoryType.HEAP, "heap");
        areas.add(area("nonHeap", "非堆", "nonHeap", memory.getNonHeapMemoryUsage(), null, null));
        addPools(areas, MemoryType.NON_HEAP, "nonHeap");
        List<GcInfo> gcs = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(gc -> new GcInfo(gc.getName(), Math.max(0, gc.getCollectionCount()), Math.max(0, gc.getCollectionTime()))).toList();
        return new MemoryInfo(areas, gcs);
    }

    private static void addPools(List<MemoryArea> areas, MemoryType type, String kind) {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage usage = pool.getUsage();
            if (pool.getType() != type || usage == null) continue;
            long threshold = pool.isUsageThresholdSupported() ? pool.getUsageThreshold() : 0;
            // 不支持时返回 null
            MemoryUsage afterGc = pool.getCollectionUsage();
            areas.add(area("pool:" + pool.getName(), pool.getName(), kind, usage, threshold > 0 ? threshold : null, afterGc == null ? null : afterGc.getUsed()));
        }
    }

    private static MemoryArea area(String id, String name, String kind, MemoryUsage usage, Long threshold, Long afterGc) {
        return new MemoryArea(id, name, kind, usage.getUsed(), usage.getCommitted(), usage.getMax() < 0 ? null : (Long) usage.getMax(), threshold, afterGc);
    }
}
