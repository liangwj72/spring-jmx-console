package com.liangwj.spring.jmxConsole.request;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.liangwj.spring.jmxConsole.TestClock;
import com.liangwj.spring.jmxConsole.json.Json;

class RequestBufferTest {

    private final TestClock clock = new TestClock();

    private static void add(RequestBuffer buffer, String path) {
        buffer.add(1, "GET", path, QueryParams.parse("a=1"), 200, 3);
    }

    private static List<String> paths(RequestLog log) {
        return log.records().stream().map(RequestRecord::path).toList();
    }

    @Test
    void 只保留最近的记录并增量读取() {
        RequestBuffer buffer = new RequestBuffer(3, clock);
        long base = clock.millis() * 1000;
        assertEquals(new RequestLog(3, base, List.of()), buffer.read(0));
        for (int i = 0; i < 5; i++) add(buffer, "/" + i);
        RequestLog log = buffer.read(0);
        assertEquals(List.of("/2", "/3", "/4"), paths(log));
        assertEquals(base + 2, log.firstId());
        assertEquals(List.of("/4"), paths(buffer.read(base + 3)));
        assertEquals(base + 2, buffer.read(base + 4).firstId());
    }

    @Test
    void 清空后编号继续递增() {
        RequestBuffer buffer = new RequestBuffer(3, clock);
        add(buffer, "/a");
        long id = buffer.read(0).firstId();
        buffer.clear();
        assertEquals(new RequestLog(3, id + 1, List.of()), buffer.read(0));
        add(buffer, "/b");
        assertEquals(id + 1, buffer.read(id).records().get(0).id());
    }

    @Test
    void 重启后编号更大() {
        RequestBuffer before = new RequestBuffer(3, clock);
        for (int i = 0; i < 100; i++) add(before, "/a");
        clock.forward(Duration.ofSeconds(1));
        assertTrue(new RequestBuffer(3, clock).read(0).firstId() > before.read(0).firstId() + 3);
        assertTrue(clock.millis() * 1000 < 1L << 53, "JavaScript 不能精确表示");
    }

    @Test
    void 返回内容的格式() {
        RequestBuffer buffer = new RequestBuffer(2, clock);
        long id = clock.millis() * 1000;
        add(buffer, "/a");
        buffer.add(5, "POST", "/b", new QueryParams(List.of(), true), 500, 7);
        assertEquals("{\"maxSize\":2,\"firstId\":" + id + ",\"records\":["
                + "{\"id\":" + id + ",\"time\":1,\"method\":\"GET\",\"path\":\"/a\",\"params\":[[\"a\",\"1\"]],\"status\":200,\"durationMs\":3},"
                + "{\"id\":" + (id + 1) + ",\"time\":5,\"method\":\"POST\",\"path\":\"/b\",\"params\":[],\"truncated\":true,\"status\":500,\"durationMs\":7}]}",
                Json.write(buffer.read(0)));
    }

    @Test
    void 内容太多时分几次返回() {
        RequestBuffer buffer = new RequestBuffer(10_000, clock);
        for (int i = 0; i < 3000; i++) add(buffer, "/" + i + "中\"\n".repeat(600));
        long after = 0;
        int total = 0;
        int rounds = 0;
        while (true) {
            RequestLog log = buffer.read(after);
            assertTrue(Json.write(log).getBytes(StandardCharsets.UTF_8).length <= 5 * 1024 * 1024);
            if (log.records().isEmpty()) break;
            assertEquals(log.firstId() + total, log.records().get(0).id());
            total += log.records().size();
            rounds++;
            after = log.records().get(log.records().size() - 1).id();
        }
        assertEquals(3000, total);
        assertTrue(rounds > 1);
    }

    @Test
    void 占用的内存有上限() {
        RequestBuffer buffer = new RequestBuffer(10_000, clock);
        for (int i = 0; i < 10_000; i++) add(buffer, "x".repeat(2048));
        long after = 0;
        long memory = 0;
        for (RequestLog log = buffer.read(0); !log.records().isEmpty(); log = buffer.read(after)) {
            for (RequestRecord r : log.records()) memory += r.memorySize();
            after = log.records().get(log.records().size() - 1).id();
        }
        assertTrue(memory <= RequestBuffer.MAX_MEMORY && memory > RequestBuffer.MAX_MEMORY * 0.9, () -> "估算占用不合理");
    }

    @Test
    void 并发写入() {
        RequestBuffer buffer = new RequestBuffer(500, clock);
        IntStream.range(0, 20_000).parallel().forEach(i -> {
            add(buffer, "/" + i);
            if (i % 100 == 0) buffer.read(0);
        });
        List<RequestRecord> records = buffer.read(0).records();
        assertEquals(500, records.size());
        assertEquals(clock.millis() * 1000 + 19_999, records.get(499).id());
        for (int i = 1; i < 500; i++) assertEquals(records.get(i - 1).id() + 1, records.get(i).id());
    }
}
