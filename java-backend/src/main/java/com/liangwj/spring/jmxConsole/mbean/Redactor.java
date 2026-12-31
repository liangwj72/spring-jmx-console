package com.liangwj.spring.jmxConsole.mbean;

import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 隐藏密码等敏感内容 */
public final class Redactor {

    static final String MASK = "******";
    private static final String SENSITIVE = "(?:password|passwd|pwd|secret|token|credential|key)";
    private static final Pattern NAME = Pattern.compile(SENSITIVE, Pattern.CASE_INSENSITIVE);
    /** 整行是 名字=值，值中可以有空格 */
    private static final Pattern LINE = Pattern.compile("^([^=\\s]*" + SENSITIVE + "[^=\\s]*)=.*$", Pattern.CASE_INSENSITIVE);
    /** 夹在其他内容中的 名字=值，例如启动命令和 JDBC 地址的参数 */
    private static final Pattern PAIR = Pattern.compile("([^\\s=&?;]*" + SENSITIVE + "[^\\s=&?;]*)=[^\\s&;]*", Pattern.CASE_INSENSITIVE);
    /** --password 值 */
    private static final Pattern OPTION = Pattern.compile("(?<=^|\\s)(--?[^\\s=]*" + SENSITIVE + "[^\\s=]*)\\s+[^\\s-]\\S*", Pattern.CASE_INSENSITIVE);
    /** 地址中的 用户:密码@ */
    private static final Pattern URL_USER = Pattern.compile("(://[^/\\s:@]*:)[^@/\\s]+@");

    /** 这些 MBean 会返回系统属性和启动参数，要检查文本内容 */
    private static final Set<String> RUNTIME_MBEANS = Set.of("java.lang:type=Runtime", "com.sun.management:type=DiagnosticCommand");

    private Redactor() {
    }

    /** 字段或键的名字是否像密码。只叫 key 的字段一般是普通的键 */
    static boolean isSensitive(String name) {
        return !name.equalsIgnoreCase("key") && NAME.matcher(name).find();
    }

    static boolean needsScan(String canonicalName) {
        return RUNTIME_MBEANS.contains(canonicalName);
    }

    /** 隐藏系统属性、启动参数这类文本中的敏感内容 */
    public static String scan(String text) {
        return text.lines().map(Redactor::scanLine).collect(Collectors.joining("\n")) + (text.endsWith("\n") ? "\n" : "");
    }

    private static String scanLine(String line) {
        if (LINE.matcher(line).matches()) return line.substring(0, line.indexOf('=') + 1) + MASK;
        String result = PAIR.matcher(line).replaceAll("$1=" + MASK);
        result = OPTION.matcher(result).replaceAll("$1 " + MASK);
        return URL_USER.matcher(result).replaceAll("$1" + MASK + "@");
    }
}
