package com.liangwj.spring.jmxConsole.mbean;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 找出对象的公开 getter。没有 getter 的对象，以及 JDK 自带的类，不按字段展开 */
final class Getters {

    record Getter(String name, Method method) {
    }

    /** 随类一起回收，不会妨碍主项目卸载类 */
    private static final ClassValue<List<Getter>> CACHE = new ClassValue<>() {
        @Override
        protected List<Getter> computeValue(Class<?> type) {
            return find(type);
        }
    };

    private Getters() {
    }

    static List<Getter> of(Class<?> type) {
        return CACHE.get(type);
    }

    private static List<Getter> find(Class<?> type) {
        if (isJdk(type) || type.isEnum() || Throwable.class.isAssignableFrom(type)) return List.of();
        List<Getter> result = new ArrayList<>();
        if (type.isRecord()) {
            for (RecordComponent c : type.getRecordComponents()) add(result, c.getName(), c.getAccessor());
            return List.copyOf(result);
        }
        Map<String, Method> found = new LinkedHashMap<>();
        for (Method m : type.getMethods()) {
            String name = propertyName(m);
            if (name != null) found.putIfAbsent(name, m);
        }
        // getMethods 的顺序不固定，按字段的声明顺序排列，其余的按名字排在后面
        Map<String, Integer> order = fieldOrder(type);
        found.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, Method> e) -> order.getOrDefault(e.getKey(), Integer.MAX_VALUE))
                        .thenComparing(Map.Entry::getKey))
                .forEach(e -> add(result, e.getKey(), e.getValue()));
        return List.copyOf(result);
    }

    private static void add(List<Getter> result, String name, Method method) {
        // 类本身可能不是 public
        if (method.trySetAccessible()) result.add(new Getter(name, method));
    }

    private static String propertyName(Method m) {
        if (m.getParameterCount() != 0 || Modifier.isStatic(m.getModifiers()) || m.isBridge() || m.isSynthetic()
                || m.getReturnType() == void.class || m.getDeclaringClass() == Object.class) return null;
        String name = m.getName();
        String property;
        if (name.startsWith("get")) property = name.substring(3);
        else if (name.startsWith("is") && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) property = name.substring(2);
        else return null;
        if (property.isEmpty() || Character.isLowerCase(property.charAt(0))) return null;
        // 与 java.beans 的规则相同：URL 这类连续大写的名字不变
        if (property.length() > 1 && Character.isUpperCase(property.charAt(0)) && Character.isUpperCase(property.charAt(1))) return property;
        return Character.toLowerCase(property.charAt(0)) + property.substring(1);
    }

    private static Map<String, Integer> fieldOrder(Class<?> type) {
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> c = type; c != null && !isJdk(c); c = c.getSuperclass()) hierarchy.add(0, c);
        Map<String, Integer> order = new HashMap<>();
        for (Class<?> c : hierarchy) {
            for (Field f : c.getDeclaredFields()) order.putIfAbsent(f.getName(), order.size());
        }
        return order;
    }

    private static boolean isJdk(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        return loader == null || loader == ClassLoader.getPlatformClassLoader();
    }
}
