package com.liangwj.spring.jmxConsole.mbean;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.management.openmbean.CompositeData;
import javax.management.openmbean.TabularData;

/** 把 Java 对象转换成返回给前端的 Value。每个值单独处理异常，一处读取失败不影响其他部分 */
public final class ValueConverter {

    static final int MAX_DEPTH = 10;
    static final int MAX_ITEMS = 5000;
    static final int SUMMARY_LENGTH = 200;
    /** 一次返回的内容上限 */
    static final int MAX_SIZE = 5 * 1024 * 1024;
    private static final int PREVIEW_ITEMS = 3;
    private static final int PREVIEW_LENGTH = 50;
    /** 每个值除文本外的大致大小 */
    private static final int NODE_SIZE = 50;
    private static final String TOO_LARGE = "内容超过大小上限，未展开";

    private static final Map<Class<?>, String> SIMPLE_TYPES = Map.ofEntries(
            Map.entry(Boolean.class, "boolean"), Map.entry(Character.class, "char"), Map.entry(Byte.class, "byte"),
            Map.entry(Short.class, "short"), Map.entry(Integer.class, "int"), Map.entry(Long.class, "long"),
            Map.entry(Float.class, "float"), Map.entry(Double.class, "double"), Map.entry(String.class, "String"),
            Map.entry(BigInteger.class, "java.math.BigInteger"), Map.entry(BigDecimal.class, "java.math.BigDecimal"));

    /** 已读出的字段。值是 Failure 表示 getter 抛出了异常 */
    private record Fields(String type, Map<String, Object> values) {
    }

    private record Failure(String message) {
    }

    private final boolean summary;
    private final boolean scan;
    private long remaining;
    /** 正在展开的上级对象，用于发现循环引用 */
    private final List<Object> parents = new ArrayList<>();

    private ValueConverter(boolean summary, boolean scan, long maxSize) {
        this.summary = summary;
        this.scan = scan;
        this.remaining = maxSize;
    }

    /** 只有一行摘要，不含下级内容，长文本只保留开头 */
    static Value summary(Object value, boolean scan) {
        return new ValueConverter(true, scan, MAX_SIZE).convert(value, 0);
    }

    static Value full(Object value, boolean scan) {
        return full(value, scan, MAX_SIZE);
    }

    static Value full(Object value, boolean scan, long maxSize) {
        return new ValueConverter(false, scan, maxSize).convert(value, MAX_DEPTH);
    }

    record Sized(Value value, int size) {
    }

    /** 同时返回大致的大小，用于限制缓存 */
    static Sized sized(Object value, int maxSize) {
        ValueConverter converter = new ValueConverter(false, false, maxSize);
        Value result = converter.convert(value, MAX_DEPTH);
        return new Sized(result, (int) (maxSize - converter.remaining));
    }

    private Value convert(Object value, int depth) {
        remaining -= NODE_SIZE;
        try {
            return expand(value, depth);
        } catch (Exception | LinkageError | StackOverflowError | AssertionError e) {
            return Value.error(Errors.describe(e));
        }
    }

    private Value expand(Object value, int depth) {
        if (value == null) return Value.ofNull();
        if (value instanceof Failure failure) return Value.error(failure.message());
        String simpleType = simpleType(value);
        if (simpleType != null) return simple(simpleType, simpleText(value));

        Collection<?> list = asList(value);
        if (list != null) return list(value, list, depth);
        Map<?, ?> map = asMap(value);
        if (map != null) return map(value, map, depth);
        Fields fields = asFields(value);
        if (fields != null) return bean(value, fields, depth);
        String text = String.valueOf(value);
        String cut = summary ? cut(text, SUMMARY_LENGTH) : fit(text);
        return Value.object(value.getClass().getName(), cut);
    }

    // ---------- 简单值 ----------

    private static String simpleType(Object value) {
        if (value instanceof Enum<?> e) return simpleName(e.getDeclaringClass());
        if (value instanceof Date) return "Date";
        if (value instanceof LocalDateTime) return "LocalDateTime";
        return SIMPLE_TYPES.get(value.getClass());
    }

    private String simpleText(Object value) {
        if (value instanceof Enum<?> e) return e.name();
        // 与浏览器的日期时间输入框格式相同，精确到秒
        if (value instanceof Date d) return dateText(LocalDateTime.ofInstant(Instant.ofEpochMilli(d.getTime()), ZoneId.systemDefault()));
        if (value instanceof LocalDateTime t) return dateText(t);
        return scan && value instanceof String s ? Redactor.scan(s) : value.toString();
    }

    private static String dateText(LocalDateTime time) {
        LocalDateTime seconds = time.truncatedTo(ChronoUnit.SECONDS);
        // toString 在秒为 0 时会省略秒
        return seconds.getSecond() == 0 ? seconds + ":00" : seconds.toString();
    }

    private Value simple(String type, String text) {
        String shown = summary ? cut(text, SUMMARY_LENGTH) : fit(text);
        return Value.simple(type, shown, shown.length() == text.length() ? null : (Integer) text.length());
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    /** 从剩余的大小中扣除文本，放不下时截断 */
    private String fit(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // JSON 中控制字符要转义，中文占 3 个字节
            remaining -= c < 0x20 ? 6 : c == '"' || c == '\\' ? 2 : c < 0x80 ? 1 : 3;
            if (remaining < 0) return text.substring(0, i) + "…";
        }
        return text;
    }

    // ---------- 集合和对象 ----------

    private boolean isParent(Object value) {
        for (Object parent : parents) if (parent == value) return true;
        return false;
    }

    private Value list(Object source, Collection<?> list, int depth) {
        int size = list.size();
        boolean cycle = isParent(source);
        boolean expand = depth > 0 && !cycle;
        List<Object> head = new ArrayList<>();
        int needed = expand ? MAX_ITEMS : PREVIEW_ITEMS;
        for (Object item : list) {
            if (head.size() >= needed) break;
            head.add(item);
        }
        String text = "列表 · " + size + " 项";
        if (!cycle && !head.isEmpty()) {
            Object first = head.get(0);
            String type = beanType(first);
            if (type != null) text += " " + type;
            else if (!isComposite(first)) {
                text += "：" + head.stream().limit(PREVIEW_ITEMS).map(this::brief).collect(Collectors.joining(", ")) + (size > PREVIEW_ITEMS ? ", …" : "");
            }
        }
        text = fit(text);
        if (!expand) return Value.list(text, size, null, cycle ? "循环引用" : null);
        if (remaining <= 0) return Value.list(text, size, null, TOO_LARGE);
        List<Value> items = new ArrayList<>();
        parents.add(source);
        try {
            for (Object item : head) {
                if (remaining <= 0) break;
                items.add(convert(item, depth - 1));
            }
        } finally {
            parents.remove(parents.size() - 1);
        }
        return Value.list(text, size, items, items.size() < head.size() ? TOO_LARGE : null);
    }

    private Value map(Object source, Map<?, ?> map, int depth) {
        int size = map.size();
        String text = "Map · " + size + " 项";
        if (isParent(source)) return Value.map(text, size, null, "循环引用");
        if (depth <= 0) return Value.map(text, size, null, null);
        if (remaining <= 0) return Value.map(text, size, null, TOO_LARGE);
        List<Value[]> entries = new ArrayList<>();
        boolean tooLarge = false;
        parents.add(source);
        try {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (entries.size() >= MAX_ITEMS) break;
                if (remaining <= 0) {
                    tooLarge = true;
                    break;
                }
                Object value = e.getKey() instanceof String name ? hide(name, e.getValue()) : e.getValue();
                entries.add(new Value[] { convert(e.getKey(), 0), convert(value, depth - 1) });
            }
        } finally {
            parents.remove(parents.size() - 1);
        }
        return Value.map(text, size, entries, tooLarge ? TOO_LARGE : null);
    }

    private Value bean(Object source, Fields bean, int depth) {
        String brief = bean.values().entrySet().stream().map(e -> e.getKey() + "=" + brief(e.getValue())).collect(Collectors.joining(", "));
        String text = fit(cut(bean.type() + " {" + brief + "}", SUMMARY_LENGTH));
        if (isParent(source)) return Value.bean(bean.type(), text, null, true, null);
        if (depth <= 0) return Value.bean(bean.type(), text, null, null, null);
        if (remaining <= 0) return Value.bean(bean.type(), text, null, null, TOO_LARGE);
        List<Object[]> fields = new ArrayList<>();
        parents.add(source);
        try {
            bean.values().forEach((name, value) -> fields.add(new Object[] { name, convert(value, depth - 1) }));
        } finally {
            parents.remove(parents.size() - 1);
        }
        return Value.bean(bean.type(), text, fields, null, null);
    }

    /** 嵌套在摘要里的值，只写类名或数量，不再深入 */
    private String brief(Object value) {
        try {
            if (value == null) return "null";
            if (value instanceof Failure) return "读取失败";
            if (simpleType(value) != null) return cut(simpleText(value), PREVIEW_LENGTH);
            Collection<?> list = asList(value);
            if (list != null) return "[" + list.size() + " 项]";
            if (value instanceof Map<?, ?> m) return "{" + m.size() + " 项}";
            if (value instanceof TabularData t) return "{" + t.size() + " 项}";
            String type = beanType(value);
            return type != null ? type + " {…}" : cut(String.valueOf(value), PREVIEW_LENGTH);
        } catch (Exception | LinkageError | StackOverflowError | AssertionError e) {
            return "读取失败";
        }
    }

    private static boolean isComposite(Object value) {
        return value != null && (asList(value) != null || value instanceof Map || value instanceof TabularData);
    }

    /** 数组和集合，不是时返回 null */
    private static Collection<?> asList(Object value) {
        if (value instanceof Collection<?> c) return c;
        if (!value.getClass().isArray()) return null;
        return new AbstractList<>() {
            @Override
            public Object get(int index) {
                return Array.get(value, index);
            }

            @Override
            public int size() {
                return Array.getLength(value);
            }
        };
    }

    private static Map<?, ?> asMap(Object value) {
        // 要先判断：TabularDataSupport 也实现了 Map，它的键是由索引列组成的 List
        if (!(value instanceof TabularData table)) return value instanceof Map<?, ?> m ? m : null;
        List<String> index = table.getTabularType().getIndexNames();
        // MXBean 的 Map 会变成只有 key 和 value 两列的表格
        boolean isMap = index.equals(List.of("key")) && table.getTabularType().getRowType().keySet().equals(Set.of("key", "value"));
        Map<Object, Object> result = new LinkedHashMap<>();
        for (Object row : table.values()) {
            CompositeData data = (CompositeData) row;
            Object key = index.size() == 1 ? data.get(index.get(0)) : index.stream().map(n -> String.valueOf(data.get(n))).collect(Collectors.joining(", "));
            result.put(key, isMap ? data.get("value") : data);
        }
        return result;
    }

    /** bean 和 CompositeData 的类名，不是时返回 null */
    private static String beanType(Object value) {
        if (value == null) return null;
        if (value instanceof CompositeData data) return simpleName(data.getCompositeType().getTypeName());
        if (simpleType(value) != null || value instanceof Failure || value instanceof Collection || value instanceof Map
                || value instanceof TabularData || value.getClass().isArray()) return null;
        return Getters.of(value.getClass()).isEmpty() ? null : simpleName(value.getClass());
    }

    private static Fields asFields(Object value) {
        String type = beanType(value);
        if (type == null) return null;
        Map<String, Object> values = new LinkedHashMap<>();
        if (value instanceof CompositeData data) {
            for (String name : data.getCompositeType().keySet()) values.put(name, hide(name, data.get(name)));
            return new Fields(type, values);
        }
        for (Getters.Getter getter : Getters.of(value.getClass())) {
            Object field;
            try {
                field = hide(getter.name(), getter.method().invoke(value));
            } catch (Exception | LinkageError e) {
                field = new Failure(Errors.describe(e));
            }
            values.put(getter.name(), field);
        }
        return new Fields(type, values);
    }

    /** 名字像密码的内容不返回。数字和布尔值不会是密码 */
    private static Object hide(String name, Object value) {
        if (value == null || value instanceof Number || value instanceof Boolean) return value;
        return Redactor.isSensitive(name) ? Redactor.MASK : value;
    }

    private static String simpleName(Class<?> type) {
        String name = simpleName(type.getName());
        // Spring 等生成的子类，名字形如 User$$SpringCGLIB$$0
        int generated = name.indexOf("$$");
        name = generated > 0 ? name.substring(0, generated) : name;
        return name.substring(name.lastIndexOf('$') + 1);
    }

    private static String simpleName(String type) {
        return type.substring(type.lastIndexOf('.') + 1);
    }
}
