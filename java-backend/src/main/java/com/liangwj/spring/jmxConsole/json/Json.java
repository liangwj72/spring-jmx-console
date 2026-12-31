package com.liangwj.spring.jmxConsole.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** JSON 读写。null 默认写出，可选字段用 {@link OmitNull} 标记后省略 */
public final class Json {

    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    private Json() {
    }

    public static String write(Object value) {
        return GSON.toJson(value);
    }

    /** 内容为空时返回 null，格式错误时抛出 JsonParseException */
    public static <T> T read(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }
}
