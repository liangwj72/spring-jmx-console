package com.liangwj.spring.jmxConsole.request;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** 保存最近的接口记录。条数和占用的内存都有上限，超出时去掉最早的 */
public class RequestBuffer {

    /** 正常的记录只有几百字节，只有大量超长的请求才会达到 */
    static final long MAX_MEMORY = 20L * 1024 * 1024;
    /** 一次最多返回 5 MB，留出外层结构的余量 */
    static final long MAX_RESPONSE = 5L * 1024 * 1024 - 1024;

    private final int maxSize;
    private final Deque<RequestRecord> records = new ArrayDeque<>();
    private long nextId;
    private long memory;

    public RequestBuffer(int maxSize, Clock clock) {
        this.maxSize = maxSize;
        // 从启动时间算起，保证主项目重启后的编号更大。否则没有刷新的页面用旧编号查询，会看不到新记录。
        // 乘 1000 后仍在 JavaScript 能精确表示的范围内
        this.nextId = clock.millis() * 1000;
    }

    public synchronized void add(long time, String method, String path, QueryParams query, int status, long durationMs) {
        RequestRecord record = new RequestRecord(nextId++, time, method, path, query.params(), query.truncated() ? true : null, status, durationMs);
        records.addLast(record);
        memory += record.memorySize();
        while (records.size() > maxSize || memory > MAX_MEMORY) memory -= records.removeFirst().memorySize();
    }

    /** 清空后编号继续递增，前端据此判断哪些记录已被清空 */
    public synchronized void clear() {
        records.clear();
        memory = 0;
    }

    /** 编号大于 after 的记录。内容太多时只返回较早的一部分，其余的下次再读 */
    public RequestLog read(long after) {
        List<RequestRecord> newer = new ArrayList<>();
        long firstId;
        synchronized (this) {
            firstId = records.isEmpty() ? nextId : records.getFirst().id();
            for (RequestRecord record : records) {
                if (record.id() > after) newer.add(record);
            }
        }
        long size = 0;
        int count = 0;
        while (count < newer.size() && (size += newer.get(count).jsonSize()) <= MAX_RESPONSE) count++;
        return new RequestLog(maxSize, firstId, newer.subList(0, count));
    }
}
