package com.liangwj.spring.jmxConsole.jvm;

import java.lang.management.ManagementFactory;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;

/**
 * 读取操作系统的数据。
 * 通过 MBean 属性读取，不直接使用 com.sun.management 的接口：其他厂商的 JVM 或裁剪过的 JRE 可能没有它。
 */
final class OsAttributes {

    private final MBeanServer server = ManagementFactory.getPlatformMBeanServer();
    private final ObjectName name;

    OsAttributes() {
        try {
            name = new ObjectName(ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME);
        } catch (MalformedObjectNameException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 取不到时返回 null。JDK 用负数表示没有数据 */
    Long number(String attribute) {
        return read(attribute) instanceof Number n && n.longValue() >= 0 ? n.longValue() : null;
    }

    /** 0 到 1 的比例，取不到时返回 NaN */
    double ratio(String attribute) {
        return read(attribute) instanceof Number n && n.doubleValue() >= 0 ? Math.min(1, n.doubleValue()) : Double.NaN;
    }

    private Object read(String attribute) {
        try {
            return server.getAttribute(name, attribute);
        } catch (JMException | RuntimeException e) {
            return null;
        }
    }
}
