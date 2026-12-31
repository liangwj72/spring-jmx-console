package com.liangwj.spring.jmxConsole.jvm;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.liangwj.spring.jmxConsole.TestClock;
import com.liangwj.spring.jmxConsole.json.Json;

class MetricSamplerTest {

    private final TestClock clock = new TestClock();
    private double value;
    private final MetricSampler sampler = new MetricSampler(clock, new MetricSampler.Source() {
        @Override
        public List<String> names() {
            return List.of("a", "b");
        }

        @Override
        public double[] read() {
            return new double[] { value++, Double.NaN };
        }
    });

    private void run(Duration time) {
        for (long i = 0; i < time.toMillis() / 5000; i++) {
            clock.forward(Duration.ofSeconds(5));
            sampler.sample();
        }
    }

    @Test
    void 按范围选择精度() {
        run(Duration.ofHours(2));
        var recent = sampler.query(Duration.ofMinutes(10), List.of("a"));
        assertEquals(5000, recent.interval());
        assertEquals(121, recent.times().size());
        assertEquals(recent.now(), recent.times().get(120));
        assertEquals(1439L, recent.series().get("a").get(120));
        assertEquals(721, sampler.query(Duration.ofHours(1), List.of("a")).times().size());

        var day = sampler.query(Duration.ofHours(24), List.of("a"));
        assertEquals(60_000, day.interval());
        assertTrue(Math.abs(day.times().size() - 120) <= 1, "实际 " + day.times().size());
    }

    @Test
    void 旧的采样会被清除() {
        run(Duration.ofHours(30));
        assertTrue(sampler.query(Duration.ofHours(1), List.of()).times().size() <= MetricSampler.MAX_FINE);
        int size = sampler.query(Duration.ofDays(30), List.of()).times().size();
        assertTrue(size >= 1440 && size <= MetricSampler.MAX_COARSE, "实际 " + size);
    }

    @Test
    void 没有取到和不存在的曲线为null() {
        run(Duration.ofSeconds(10));
        var metrics = sampler.query(Duration.ofMinutes(10), List.of("b", "none"));
        assertEquals(Arrays.asList(null, null), metrics.series().get("b"));
        assertEquals(Arrays.asList(null, null), metrics.series().get("none"));
    }

    @Test
    void 大整数不用科学计数法() {
        value = 6_442_450_944.0;
        run(Duration.ofSeconds(5));
        assertTrue(Json.write(sampler.query(Duration.ofMinutes(10), List.of("a"))).contains("[6442450944]"));
    }

    @Test
    void 系统时间被调回去后仍然递增() {
        run(Duration.ofMinutes(10));
        clock.forward(Duration.ofMinutes(-5));
        run(Duration.ofMinutes(1));
        List<Long> times = sampler.query(Duration.ofMinutes(10), List.of()).times();
        for (int i = 1; i < times.size(); i++) assertTrue(times.get(i) > times.get(i - 1));
    }

    @Test
    void 真实的指标() throws Exception {
        MetricSampler real = new MetricSampler(clock);
        real.sample();
        clock.forward(Duration.ofSeconds(5));
        long end = System.nanoTime() + 200_000_000;
        while (System.nanoTime() < end) Thread.onSpinWait();
        real.sample();
        var series = real.query(Duration.ofMinutes(10), List.of("memory.heap.used", "cpu.process", "cpu.system", "threads.live", "classes.loaded")).series();
        assertTrue(series.get("memory.heap.used").get(1).longValue() > 0);
        assertNull(series.get("cpu.process").get(0));
        assertNull(series.get("cpu.system").get(0));
        assertNotNull(series.get("cpu.system").get(1));
        double cpu = series.get("cpu.process").get(1).doubleValue();
        assertTrue(cpu > 0 && cpu <= 1, "实际 " + cpu);
        assertTrue(series.get("threads.live").get(1).intValue() > 0);
    }
}
