package com.liangwj.spring.jmxConsole.request;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.liangwj.spring.jmxConsole.mbean.Redactor;

/**
 * 解码、限制长度并脱敏后的查询参数。
 * 在主项目的请求线程中执行，内容由请求方决定，所以耗时必须与长度成正比，不能使用会反复回溯的正则表达式
 */
record QueryParams(List<List<String>> params, boolean truncated) {

    /** 全部参数的名字和值合计的最大字符数 */
    static final int MAX_LENGTH = 2048;
    static final int MAX_COUNT = 100;
    private static final QueryParams EMPTY = new QueryParams(List.of(), false);

    /** 不能用 getParameter 代替：它会读取表单请求体，主项目就读不到了 */
    static QueryParams parse(String raw) {
        if (raw == null || raw.isEmpty()) return EMPTY;
        List<List<String>> params = new ArrayList<>();
        int remaining = MAX_LENGTH;
        for (int start = 0; start < raw.length();) {
            int end = raw.indexOf('&', start);
            if (end < 0) end = raw.length();
            String pair = raw.substring(start, end);
            start = end + 1;
            if (pair.isEmpty()) continue;
            if (remaining == 0 || params.size() == MAX_COUNT) return new QueryParams(params, true);

            int eq = pair.indexOf('=');
            String name = decode(eq < 0 ? pair : pair.substring(0, eq));
            String value = eq < 0 ? "" : decode(pair.substring(eq + 1));
            boolean sensitive = Redactor.isSensitive(name);
            if (sensitive && !value.isEmpty()) value = Redactor.MASK;
            boolean cut = name.length() + value.length() > remaining;
            if (cut) {
                name = limit(name, remaining);
                value = limit(value, remaining - name.length());
            }
            remaining -= name.length() + value.length();
            params.add(List.of(name, sensitive ? value : Redactor.scanParam(value)));
            if (cut) return new QueryParams(params, true);
        }
        return new QueryParams(params, false);
    }

    /** 编码不正确时返回原文 */
    static String decode(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return text;
        }
    }

    private static String limit(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length);
    }
}
