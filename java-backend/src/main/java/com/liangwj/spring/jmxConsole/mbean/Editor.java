package com.liangwj.spring.jmxConsole.mbean;

import java.util.List;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.json.OmitNull;

/** 输入控件，对应契约中的 Editor */
public record Editor(
        String kind,
        String type,
        boolean nullable,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) List<String> options,
        @JsonAdapter(value = OmitNull.class, nullSafe = false) Editor element) {
}
