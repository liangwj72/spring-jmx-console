package com.liangwj.spring.jmxConsole.mbean;

import java.util.List;
import java.util.Map;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.json.OmitNull;

/** MBean 的元数据，对应契约中的同名类型 */
public record MBeanDetail(String name, String className, String description, List<AttributeInfo> attributes, List<OperationInfo> operations,
        List<NotificationInfo> notifications, Map<String, String> descriptor) {

    public record AttributeInfo(String name, String type, String description, boolean readable, boolean writable,
            @JsonAdapter(value = OmitNull.class, nullSafe = false) Editor editor, Map<String, String> descriptor,
            @JsonAdapter(value = OmitNull.class, nullSafe = false) String notEditableReason) {
    }

    public record ParameterInfo(String name, String type, String description,
            @JsonAdapter(value = OmitNull.class, nullSafe = false) Editor editor) {
    }

    public record OperationInfo(String name, String description, String returnType, List<ParameterInfo> parameters, String impact,
            Map<String, String> descriptor) {
    }

    public record NotificationInfo(List<String> types, String description) {
    }
}
