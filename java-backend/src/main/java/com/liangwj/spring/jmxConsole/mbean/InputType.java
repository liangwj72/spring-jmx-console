package com.liangwj.spring.jmxConsole.mbean;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/**
 * 属性或参数的类型：决定用什么控件输入，并把提交的内容转换成这个类型。
 *
 * @param options MXBean 中的枚举声明为 String，可选的值要单独记录；其他类型为 null
 */
record InputType(Class<?> type, List<String> options) {

    private static final Map<String, Class<?>> PRIMITIVES = Map.of(
            "boolean", boolean.class, "char", char.class, "byte", byte.class, "short", short.class,
            "int", int.class, "long", long.class, "float", float.class, "double", double.class);
    private static final Map<Class<?>, Class<?>> UNBOXED = Map.of(
            Boolean.class, boolean.class, Byte.class, byte.class, Short.class, short.class, Integer.class, int.class,
            Long.class, long.class, Float.class, float.class, Double.class, double.class);
    private static final Map<Class<?>, Integer> INTEGER_BITS = Map.of(byte.class, 8, short.class, 16, int.class, 32, long.class, 64);
    private static final Pattern INTEGER = Pattern.compile("[+-]?\\d+");
    /** 避免解析几十万位的数字占用大量 CPU */
    private static final int MAX_NUMBER_LENGTH = 1000;

    /** 提交的内容不正确 */
    static class InvalidInputException extends Exception {
        InvalidInputException(String message) {
            super(message);
        }
    }

    /**
     * @param typeName     JMX 给出的类型名
     * @param originalType MXBean 中转换前的类型名，没有时为 null
     */
    static InputType of(String typeName, String originalType, ClassLoader... loaders) {
        Class<?> type = resolve(typeName, loaders);
        List<String> options = null;
        if (originalType != null && (type == String.class || type == String[].class)) {
            Class<?> original = resolve(originalType, loaders);
            if (original != null && original.isArray()) original = original.getComponentType();
            if (original != null && original.isEnum()) options = names(original);
        }
        return new InputType(type, options);
    }

    private static Class<?> resolve(String name, ClassLoader... loaders) {
        Class<?> primitive = PRIMITIVES.get(name);
        if (primitive != null) return primitive;
        for (ClassLoader loader : loaders) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException | LinkageError e) {
                // 换下一个 ClassLoader
            }
        }
        return null;
    }

    /** 把 [Ljava.lang.String; 这样的数组名写成 java.lang.String[] */
    static String displayName(String typeName) {
        int dimensions = typeName.lastIndexOf('[') + 1;
        if (dimensions == 0) return typeName;
        String element = typeName.substring(dimensions);
        String name = switch (element.charAt(0)) {
            case 'Z' -> "boolean";
            case 'B' -> "byte";
            case 'C' -> "char";
            case 'S' -> "short";
            case 'I' -> "int";
            case 'J' -> "long";
            case 'F' -> "float";
            case 'D' -> "double";
            default -> element.substring(1, element.length() - 1);
        };
        return name + "[]".repeat(dimensions);
    }

    private static List<String> names(Class<?> enumType) {
        return Arrays.stream(enumType.getEnumConstants()).map(e -> ((Enum<?>) e).name()).toList();
    }

    private InputType element() {
        return new InputType(type.getComponentType(), options);
    }

    private Class<?> unboxed() {
        return UNBOXED.getOrDefault(type, type);
    }

    private String shortName() {
        return unboxed().getSimpleName();
    }

    /** 无法在页面上输入时返回 null */
    Editor editor() {
        if (type == null) return null;
        String name = displayName(type.getName());
        boolean nullable = !type.isPrimitive();
        if (type.isArray()) {
            Editor element = element().editor();
            return element == null || element.kind().equals("list") ? null : new Editor("list", name, true, null, element);
        }
        if (options != null) return new Editor("enum", name, nullable, options, null);
        if (type.isEnum()) return new Editor("enum", name, nullable, names(type), null);
        Class<?> unboxed = unboxed();
        String kind;
        if (unboxed == boolean.class) kind = "boolean";
        else if (INTEGER_BITS.containsKey(unboxed) || unboxed == float.class || unboxed == double.class
                || type == BigInteger.class || type == BigDecimal.class) kind = "number";
        else if (type == String.class) kind = "text";
        else if (type == Date.class || type == LocalDateTime.class) kind = "datetime";
        else return null;
        return new Editor(kind, name, nullable, null, null);
    }

    /** 可写但没有输入控件时，说明原因 */
    String notEditableReason(String typeName) {
        if (type != null && Collection.class.isAssignableFrom(type)) return "元素类型未知，写错类型会导致业务代码出错，因此不能在页面上编辑";
        if (type != null && Map.class.isAssignableFrom(type) || typeName.endsWith(".TabularData")) return "Map 只能查看，不能在页面上编辑";
        String name = displayName(typeName);
        return name.substring(name.lastIndexOf('.') + 1) + " 是复杂对象，不能在页面上编辑";
    }

    /** 只用于 editor 不为 null 的类型 */
    Object parse(JsonElement input) throws InvalidInputException {
        if (input.isJsonNull()) {
            if (type.isPrimitive()) throw new InvalidInputException(shortName() + " 不能是 null");
            return null;
        }
        if (type.isArray()) {
            if (!(input instanceof JsonArray items)) throw new InvalidInputException("应该提交一个列表");
            Object array = Array.newInstance(type.getComponentType(), items.size());
            for (int i = 0; i < items.size(); i++) {
                try {
                    Array.set(array, i, element().parse(items.get(i)));
                } catch (InvalidInputException e) {
                    throw new InvalidInputException("第 " + i + " 项：" + e.getMessage());
                }
            }
            return array;
        }
        if (!(input instanceof JsonPrimitive text) || !text.isString()) throw new InvalidInputException("提交的值应该是字符串");
        return parseText(text.getAsString());
    }

    private Object parseText(String text) throws InvalidInputException {
        if (type == String.class) {
            if (options != null && !options.contains(text)) throw invalid(text);
            return text;
        }
        if (type.isEnum()) {
            for (Object constant : type.getEnumConstants()) if (((Enum<?>) constant).name().equals(text)) return constant;
            throw invalid(text);
        }
        Class<?> unboxed = unboxed();
        if (unboxed == boolean.class) {
            if (!text.equals("true") && !text.equals("false")) throw invalid(text);
            return Boolean.valueOf(text);
        }
        if (type == Date.class || type == LocalDateTime.class) {
            try {
                LocalDateTime time = LocalDateTime.parse(text);
                return type == Date.class ? Date.from(time.atZone(ZoneId.systemDefault()).toInstant()) : time;
            } catch (DateTimeParseException e) {
                throw invalid(text);
            }
        }
        if (text.length() > MAX_NUMBER_LENGTH) throw new InvalidInputException("数字太长");
        Integer bits = INTEGER_BITS.get(unboxed);
        if (bits != null || type == BigInteger.class) {
            if (!INTEGER.matcher(text).matches()) throw invalid(text);
            BigInteger number = new BigInteger(text);
            if (bits == null) return number;
            if (number.bitLength() >= bits) throw new InvalidInputException(text + " 超出 " + shortName() + " 的范围");
            return switch (bits) {
                case 8 -> number.byteValue();
                case 16 -> number.shortValue();
                case 32 -> number.intValue();
                default -> number.longValue();
            };
        }
        try {
            if (unboxed == double.class) return Double.valueOf(text);
            if (unboxed == float.class) return Float.valueOf(text);
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            throw invalid(text);
        }
    }

    private InvalidInputException invalid(String text) {
        return new InvalidInputException("“" + text + "” 不是有效的 " + shortName());
    }
}
