package com.liangwj.spring.jmxConsole.jvm;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** 每次采样读取的指标。曲线的名字见契约中的 Metrics */
class JvmMetrics implements MetricSampler.Source {

    private final OsAttributes os = new OsAttributes();
    private final int processors = Runtime.getRuntime().availableProcessors();
    private final List<String> names = new ArrayList<>();
    private final List<DoubleSupplier> readers = new ArrayList<>();
    private Long lastCpuTime;
    private long lastNanos;
    private boolean systemCpuStarted;

    JvmMetrics() {
        var memory = ManagementFactory.getMemoryMXBean();
        addMemory("heap", memory::getHeapMemoryUsage);
        addMemory("nonHeap", memory::getNonHeapMemoryUsage);
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) addMemory("pool:" + pool.getName(), pool::getUsage);
        add("cpu.process", this::processCpu);
        add("cpu.system", this::systemCpu);
        var threads = ManagementFactory.getThreadMXBean();
        add("threads.live", threads::getThreadCount);
        add("threads.daemon", threads::getDaemonThreadCount);
        var classes = ManagementFactory.getClassLoadingMXBean();
        add("classes.loaded", classes::getLoadedClassCount);
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            add("gc." + gc.getName() + ".count", () -> Math.max(0, gc.getCollectionCount()));
        }
    }

    private void add(String name, DoubleSupplier reader) {
        names.add(name);
        readers.add(reader);
    }

    private void addMemory(String id, Supplier<MemoryUsage> usage) {
        add("memory." + id + ".used", () -> {
            MemoryUsage u = usage.get();
            return u == null ? Double.NaN : u.getUsed();
        });
        add("memory." + id + ".committed", () -> {
            MemoryUsage u = usage.get();
            return u == null ? Double.NaN : u.getCommitted();
        });
    }

    /**
     * 两次采样之间占用全部处理器的比例，第一次没有数据。
     * 不用 ProcessCpuLoad：它按距离上次调用的时间计算，其他地方读取这个属性会影响结果。
     */
    private double processCpu() {
        Long cpuTime = os.number("ProcessCpuTime");
        long now = System.nanoTime();
        double result = Double.NaN;
        if (cpuTime != null && lastCpuTime != null && now > lastNanos) {
            result = Math.max(0, Math.min(1, (double) (cpuTime - lastCpuTime) / (now - lastNanos) / processors));
        }
        lastCpuTime = cpuTime;
        lastNanos = now;
        return result;
    }

    /** 第一次读取时 JDK 没有可以比较的数据，返回的 0 不是真实值 */
    private double systemCpu() {
        double value = os.ratio("CpuLoad");
        if (systemCpuStarted) return value;
        systemCpuStarted = true;
        return Double.NaN;
    }

    @Override
    public List<String> names() {
        return names;
    }

    @Override
    public double[] read() {
        double[] values = new double[readers.size()];
        for (int i = 0; i < values.length; i++) {
            try {
                values[i] = readers.get(i).getAsDouble();
            } catch (RuntimeException e) {
                values[i] = Double.NaN;
            }
        }
        return values;
    }
}
