package com.liangwj.spring.jmxConsole.jvm;

import java.util.List;

/** 返回给前端的 JVM 状态，名字和含义见契约 */
public final class JvmInfo {

    private JvmInfo() {
    }

    public record Summary(RuntimeInfo runtime, OsInfo os, ClassInfo classes, ThreadCounts threads, int pendingFinalization,
            List<String> vmArguments, List<String> classPath, List<String> libraryPath) {
    }

    public record RuntimeInfo(String vm, String vendor, String javaVersion, String name, long startTime, long uptimeMs, Long processCpuMs,
            String jit, Long jitTimeMs) {
    }

    public record OsInfo(String name, String arch, int processors, Long physicalTotal, Long physicalFree, Long swapTotal, Long swapFree,
            Long committedVirtual) {
    }

    public record ClassInfo(int loaded, long totalLoaded, long unloaded, boolean verbose) {
    }

    public record ThreadCounts(int live, int peak, int daemon, long totalStarted) {
    }

    public record MemoryInfo(List<MemoryArea> areas, List<GcInfo> gcs) {
    }

    public record MemoryArea(String id, String name, String kind, long used, long committed, Long max, Long threshold, Long afterGc) {
    }

    public record GcInfo(String name, long count, long timeMs) {
    }

    public record ThreadList(long time, int peak, List<ThreadSummary> threads) {
    }

    public record ThreadSummary(long id, String name, String state, boolean daemon, Double cpuMs) {
    }

    public record ThreadDetail(long id, String name, String state, boolean daemon, Double cpuMs, long time, long blockedCount, long waitedCount,
            WaitingFor waitingFor, List<String> heldLocks, String stack) {
    }

    public record WaitingFor(String lock, Long ownerId, String ownerName) {
    }

    /** 死锁环中的一个线程，等待的锁由下一个线程持有 */
    public record DeadlockedThread(long id, String name, String lock) {
    }
}
