package com.liangwj.spring.jmxConsole.request;

import java.util.List;

/** 对应契约中的 RequestLog */
public record RequestLog(int maxSize, long firstId, List<RequestRecord> records) {
}
