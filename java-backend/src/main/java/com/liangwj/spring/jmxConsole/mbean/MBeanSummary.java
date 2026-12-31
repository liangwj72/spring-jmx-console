package com.liangwj.spring.jmxConsole.mbean;

/** 列表中的一个 MBean，对应契约中的 MBeanSummary */
public record MBeanSummary(String name, String className, int attributeCount, int operationCount, String description, boolean builtin) {
}
