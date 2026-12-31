package com.liangwj.spring.jmxConsole.mbean;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.google.gson.JsonParser;
import com.liangwj.spring.jmxConsole.json.Json;
import com.liangwj.spring.jmxConsole.mbean.InputType.InvalidInputException;

class InputTypeTest {

    enum Level {
        LOW, HIGH
    }

    private static InputType of(String type) {
        return InputType.of(type, null, InputTypeTest.class.getClassLoader());
    }

    private static Object parse(String type, String json) throws Exception {
        return of(type).parse(JsonParser.parseString(json));
    }

    @Test
    void 输入控件() {
        assertEquals("{\"kind\":\"number\",\"type\":\"int\",\"nullable\":false}", Json.write(of("int").editor()));
        assertEquals("{\"kind\":\"number\",\"type\":\"java.lang.Long\",\"nullable\":true}", Json.write(of("java.lang.Long").editor()));
        assertEquals("{\"kind\":\"enum\",\"type\":\"" + Level.class.getName() + "\",\"nullable\":true,\"options\":[\"LOW\",\"HIGH\"]}",
                Json.write(of(Level.class.getName()).editor()));
        assertEquals("{\"kind\":\"list\",\"type\":\"int[]\",\"nullable\":true,\"element\":{\"kind\":\"number\",\"type\":\"int\",\"nullable\":false}}",
                Json.write(of("[I").editor()));
        for (String type : new String[] { "java.util.List", "java.util.Map", "[[I", "java.lang.Object", "no.such.Type", "void" }) {
            assertNull(of(type).editor(), type);
        }
        // MXBean 的枚举
        Editor editor = InputType.of("java.lang.String", Level.class.getName(), getClass().getClassLoader()).editor();
        assertEquals("enum", editor.kind());
    }

    @Test
    void 类型名() {
        assertEquals("java.lang.String[]", InputType.displayName("[Ljava.lang.String;"));
        assertEquals("int[][]", InputType.displayName("[[I"));
        assertEquals("java.util.List", InputType.displayName("java.util.List"));
    }

    @Test
    void 转换() throws Exception {
        assertEquals(Integer.MIN_VALUE, parse("int", "\"-2147483648\""));
        assertEquals(9007199254740993L, parse("java.lang.Long", "\"9007199254740993\""));
        assertEquals((byte) 127, parse("byte", "\"127\""));
        assertEquals(1.5, parse("double", "\"1.5\""));
        assertEquals(new BigDecimal("1.10"), parse("java.math.BigDecimal", "\"1.10\""));
        assertEquals(true, parse("boolean", "\"true\""));
        assertEquals("", parse("java.lang.String", "\"\""));
        assertNull(parse("java.lang.String", "null"));
        assertEquals(Level.HIGH, parse(Level.class.getName(), "\"HIGH\""));
        LocalDateTime time = LocalDateTime.of(2026, 12, 31, 8, 0);
        assertEquals(time, parse("java.time.LocalDateTime", "\"2026-12-31T08:00\""));
        assertEquals(Date.from(time.atZone(ZoneId.systemDefault()).toInstant()), parse("java.util.Date", "\"2026-12-31T08:00:00\""));
        assertArrayEquals(new int[] { 1, 2 }, (int[]) parse("[I", "[\"1\",\"2\"]"));
        assertArrayEquals(new String[] { "a", null }, (String[]) parse("[Ljava.lang.String;", "[\"a\",null]"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
            "int     | \"99999999999\" | 99999999999 超出 int 的范围",
            "int     | \"1.5\"         | “1.5” 不是有效的 int",
            "int     | null            | int 不能是 null",
            "int     | 1               | 提交的值应该是字符串",
            "boolean | \"yes\"         | “yes” 不是有效的 boolean",
            "double  | \"\"            | “” 不是有效的 double",
            "[I      | [\"1\",\"x\"]   | 第 1 项：“x” 不是有效的 int",
            "[I      | \"1\"           | 应该提交一个列表",
            "java.util.Date | \"昨天\" | “昨天” 不是有效的 Date",
    })
    void 不正确的内容(String type, String json, String message) {
        assertEquals(message, assertThrows(InvalidInputException.class, () -> parse(type, json)).getMessage());
    }
}
