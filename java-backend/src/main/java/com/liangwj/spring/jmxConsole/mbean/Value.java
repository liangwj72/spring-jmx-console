package com.liangwj.spring.jmxConsole.mbean;

import java.util.List;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.json.OmitNull;

/**
 * MBean 的值，对应契约中的 Value。各种 kind 用到的字段不同，没有用到的不写出。
 *
 * @param omitted 没有完整展开的原因，因层级太深而没有展开时不填
 */
public record Value(
        String kind,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) String type,
        String text,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) Integer length,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) Integer size,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) List<Value> items,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) List<Object[]> fields,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) List<Value[]> entries,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) Boolean cycle,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) String omitted) {

    static Value ofNull() {
        return new Value("null", null, "null", null, null, null, null, null, null, null);
    }

    static Value error(String text) {
        return new Value("error", null, text, null, null, null, null, null, null, null);
    }

    static Value simple(String type, String text, Integer length) {
        return new Value("simple", type, text, length, null, null, null, null, null, null);
    }

    static Value object(String type, String text) {
        return new Value("object", type, text, null, null, null, null, null, null, null);
    }

    static Value list(String text, int size, List<Value> items, String omitted) {
        return new Value("list", "List", text, null, size, items, null, null, null, omitted);
    }

    static Value map(String text, int size, List<Value[]> entries, String omitted) {
        return new Value("map", "Map", text, null, size, null, null, entries, null, omitted);
    }

    static Value bean(String type, String text, List<Object[]> fields, Boolean cycle, String omitted) {
        return new Value("bean", type, text, null, null, null, fields, null, cycle, omitted);
    }
}
