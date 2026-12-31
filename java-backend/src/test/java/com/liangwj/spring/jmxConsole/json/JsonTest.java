package com.liangwj.spring.jmxConsole.json;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParseException;
import com.google.gson.annotations.JsonAdapter;

class JsonTest {

    interface Value {
    }

    record Simple(String kind, String text) implements Value {
    }

    record Item(Long max, @JsonAdapter(value = OmitNull.class, nullSafe = false) Value value,
            @JsonAdapter(value = OmitNull.class, nullSafe = false) List<Value> items, String last) {
    }

    @Test
    void 默认写出null_可选字段省略() {
        assertEquals("{\"max\":null,\"last\":null}", Json.write(new Item(null, null, null, null)));
    }

    @Test
    void 可选字段有值时按实际类型写出() {
        Value v = new Simple("simple", null);
        assertEquals("{\"max\":1,\"value\":{\"kind\":\"simple\",\"text\":null},\"items\":[{\"kind\":\"simple\",\"text\":null}],\"last\":\"x\"}",
                Json.write(new Item(1L, v, List.of(v), "x")));
    }

    @Test
    void 中文_大数字和特殊字符不变() {
        assertEquals("{\"kind\":\"9007199254740993\",\"text\":\"中文<b>&'\"}", Json.write(new Simple("9007199254740993", "中文<b>&'")));
        assertEquals(new Simple("9007199254740993", "中文"), Json.read("{\"kind\":\"9007199254740993\",\"text\":\"中文\"}", Simple.class));
        assertEquals("9007199254740993", Json.write(9007199254740993L));
    }

    @Test
    void 格式错误时抛出异常() {
        assertThrows(JsonParseException.class, () -> Json.read("{\"kind\":", Simple.class));
        assertThrows(JsonParseException.class, () -> Json.read("[1]", Simple.class));
    }
}
