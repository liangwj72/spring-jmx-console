package com.liangwj.spring.jmxConsole.json;

import java.io.IOException;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

/**
 * 对应契约中的可选字段 x?：值为 null 时不写出这个字段。
 * 用法：在字段上标注 {@code @JsonAdapter(value = OmitNull.class, nullSafe = false)}
 */
public final class OmitNull implements TypeAdapterFactory {

    @Override
    public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
        return new TypeAdapter<>() {
            @Override
            public void write(JsonWriter out, T value) throws IOException {
                if (value != null) {
                    // 按实际类型写出，字段声明为接口时也能写出内容
                    gson.toJson(value, value.getClass(), out);
                    return;
                }
                boolean before = out.getSerializeNulls();
                out.setSerializeNulls(false);
                try {
                    out.nullValue();
                } finally {
                    out.setSerializeNulls(before);
                }
            }

            @Override
            public T read(JsonReader in) throws IOException {
                return gson.getAdapter(type).read(in);
            }
        };
    }
}
