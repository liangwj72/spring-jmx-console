package com.liangwj.spring.jmxConsole.jvm;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/** 定时采样，只保存在内存中：每 5 秒一个点保留 1 小时，每 1 分钟一个点保留 24 小时 */
public class MetricSampler {

    private static final Log log = LogFactory.getLog(MetricSampler.class);

    static final long FINE = 5_000;
    static final long COARSE = 60_000;
    private static final long FINE_KEEP = Duration.ofHours(1).toMillis();
    private static final long COARSE_KEEP = Duration.ofHours(24).toMillis();
    /** 每次间隔总会比 5 秒稍长，条数上限只用来防止系统时间异常时无限增长 */
    static final int MAX_FINE = (int) (FINE_KEEP / FINE) + 10;
    static final int MAX_COARSE = (int) (COARSE_KEEP / COARSE) + 10;

    /** 指标的来源。NaN 表示没有取到 */
    interface Source {
        List<String> names();

        double[] read();
    }

    /** 对应契约中的 Metrics */
    public record Metrics(long now, long interval, List<Long> times, Map<String, List<Number>> series) {
    }

    private record Sample(long time, double[] values) {
    }

    private final Clock clock;
    private final Source source;
    private final List<String> names;
    private final Deque<Sample> fine = new ArrayDeque<>();
    private final Deque<Sample> coarse = new ArrayDeque<>();
    private ScheduledExecutorService executor;
    private boolean failed;

    public MetricSampler(Clock clock) {
        this(clock, new JvmMetrics());
    }

    MetricSampler(Clock clock, Source source) {
        this.clock = clock;
        this.source = source;
        this.names = source.names();
    }

    public void start() {
        executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "jmx-console-sampler");
            thread.setDaemon(true);
            return thread;
        });
        // 不用 scheduleAtFixedRate：进程暂停后恢复时，它会连续补上错过的采样
        executor.scheduleWithFixedDelay(this::sampleSafely, 0, FINE, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        if (executor != null) executor.shutdownNow();
    }

    /** 抛出异常会让定时任务停止 */
    private void sampleSafely() {
        try {
            sample();
        } catch (RuntimeException | LinkageError e) {
            if (!failed) log.warn("JMX 控制台采样失败，之后不再重复提示：" + e);
            failed = true;
        }
    }

    void sample() {
        double[] values = source.read();
        synchronized (this) {
            Sample sample = new Sample(clock.millis(), values);
            boolean newMinute = coarse.isEmpty() || sample.time() / COARSE != coarse.getLast().time() / COARSE;
            add(fine, sample, FINE_KEEP, MAX_FINE);
            if (newMinute) add(coarse, sample, COARSE_KEEP, MAX_COARSE);
        }
    }

    private static void add(Deque<Sample> samples, Sample sample, long keep, int max) {
        // 系统时间被调回去时，去掉“未来”的点，保证时间递增
        while (!samples.isEmpty() && samples.getLast().time() >= sample.time()) samples.removeLast();
        samples.add(sample);
        while (samples.size() > max || samples.getFirst().time() < sample.time() - keep) samples.removeFirst();
    }

    /** @param requested 曲线的名字，不存在的曲线全部为 null */
    public synchronized Metrics query(Duration range, List<String> requested) {
        long now = clock.millis();
        boolean useFine = range.toMillis() <= FINE_KEEP;
        List<Sample> samples = (useFine ? fine : coarse).stream().filter(s -> s.time() >= now - range.toMillis()).toList();
        Map<String, List<Number>> series = new LinkedHashMap<>();
        for (String name : requested) {
            int index = names.indexOf(name);
            if (index < 0) {
                series.put(name, Collections.nCopies(samples.size(), null));
                continue;
            }
            List<Number> values = new ArrayList<>(samples.size());
            for (Sample s : samples) values.add(toNumber(s.values()[index]));
            series.put(name, values);
        }
        return new Metrics(now, useFine ? FINE : COARSE, samples.stream().map(Sample::time).toList(), series);
    }

    /** 整数不写成 1.23E8 的形式 */
    private static Number toNumber(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return null;
        if (value == Math.rint(value)) return (long) value;
        return value;
    }
}
