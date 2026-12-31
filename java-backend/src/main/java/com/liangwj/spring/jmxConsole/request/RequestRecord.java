package com.liangwj.spring.jmxConsole.request;

import java.util.List;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.json.OmitNull;

/** 一条接口记录，对应契约中的 RequestRecord。params 的每一项是 [名字, 值]，已脱敏 */
public record RequestRecord(long id, long time, String method, String path, List<List<String>> params,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) Boolean truncated, int status, long durationMs) {

    /** 估算占用的内存，字节 */
    long memorySize() {
        long chars = method.length() + path.length();
        for (List<String> param : params) chars += param.get(0).length() + param.get(1).length();
        return 200 + chars * 2 + params.size() * 120L;
    }

    /** 估算写成 JSON 后的字节数，只多不少 */
    long jsonSize() {
        long size = 200 + jsonSize(method) + jsonSize(path);
        for (List<String> param : params) size += 8 + jsonSize(param.get(0)) + jsonSize(param.get(1));
        return size;
    }

    private static long jsonSize(String text) {
        long size = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c == '\u2028' || c == '\u2029') size += 6;
            else if (c == '"' || c == '\\') size += 2;
            else size += c < 0x80 ? 1 : 3;
        }
        return size;
    }
}
