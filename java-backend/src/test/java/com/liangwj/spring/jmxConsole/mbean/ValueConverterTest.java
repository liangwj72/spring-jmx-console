package com.liangwj.spring.jmxConsole.mbean;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import javax.management.ObjectName;

import org.junit.jupiter.api.Test;

import com.liangwj.spring.jmxConsole.json.Json;

class ValueConverterTest {

    enum Level {
        LOW, HIGH {
            @Override
            public String toString() {
                return "很高";
            }
        }
    }

    // 不是 public 的类也要能读取
    static class User {
        private final String name;
        private final int age;
        User friend;

        User(String name, int age) {
            this.name = name;
            this.age = age;
        }

        public User getFriend() {
            return friend;
        }

        public int getAge() {
            return age;
        }

        public String getName() {
            return name;
        }
    }

    record Account(String login, String password, String apiKey, Integer tokenCount, String key) {
    }

    static class Mixed {
        public String getOk() {
            return "好";
        }

        public String getBroken() {
            throw new IllegalStateException("坏了");
        }

        public boolean isActive() {
            return true;
        }

        public String getURL() {
            return "u";
        }

        public String get() {
            return "不是属性";
        }

        public String getting() {
            return "不是属性";
        }

        public void getNothing() {
        }

        public String getWith(int x) {
            return "有参数";
        }
    }

    static class NoGetter {
        @Override
        public String toString() {
            return "没有 getter";
        }
    }

    private static String full(Object value) {
        return Json.write(ValueConverter.full(value, false));
    }

    private static Value summary(Object value) {
        return ValueConverter.summary(value, false);
    }

    @Test
    void 简单值() {
        assertEquals("{\"kind\":\"null\",\"text\":\"null\"}", full(null));
        assertEquals("{\"kind\":\"simple\",\"type\":\"long\",\"text\":\"9007199254740993\"}", full(9007199254740993L));
        assertEquals("{\"kind\":\"simple\",\"type\":\"boolean\",\"text\":\"true\"}", full(true));
        assertEquals("{\"kind\":\"simple\",\"type\":\"String\",\"text\":\"\"}", full(""));
        assertEquals("{\"kind\":\"simple\",\"type\":\"java.math.BigDecimal\",\"text\":\"1.10\"}", full(new BigDecimal("1.10")));
        // 枚举用 name()，提交时才能转换回来
        assertEquals("{\"kind\":\"simple\",\"type\":\"Level\",\"text\":\"HIGH\"}", full(Level.HIGH));
        assertEquals("{\"kind\":\"object\",\"type\":\"java.time.Duration\",\"text\":\"PT3S\"}", full(Duration.ofSeconds(3)));
        assertEquals("没有 getter", ValueConverter.full(new NoGetter(), false).text());
    }

    @Test
    void 日期时间精确到秒() {
        LocalDateTime time = LocalDateTime.of(2026, 12, 31, 8, 0, 0, 123_000_000);
        assertEquals("2026-12-31T08:00:00", summary(time).text());
        assertEquals("2026-12-31T08:00:00", summary(Date.from(time.atZone(ZoneId.systemDefault()).toInstant())).text());
    }

    @Test
    void 列表和数组() {
        assertEquals("列表 · 5 项：1, 2, 3, …", summary(List.of(1, 2, 3, 4, 5)).text());
        assertEquals("列表 · 0 项", summary(new String[0]).text());
        assertEquals("列表 · 1 项 User", summary(List.of(new User("a", 1))).text());
        assertEquals("列表 · 1 项", summary(new int[][] { { 1 } }).text());
        assertNull(summary(List.of(1)).items());
        assertEquals("{\"kind\":\"list\",\"type\":\"List\",\"text\":\"列表 · 1 项：8080\",\"size\":1,"
                + "\"items\":[{\"kind\":\"simple\",\"type\":\"int\",\"text\":\"8080\"}]}", full(new int[] { 8080 }));
    }

    @Test
    void bean的字段按声明顺序_循环引用不展开() {
        User a = new User("李四", 9), b = new User("王五", 7);
        a.friend = b;
        b.friend = a;
        Value value = ValueConverter.full(a, false);
        assertEquals("User {name=李四, age=9, friend=User {…}}", value.text());
        assertEquals(List.of("name", "age", "friend"), value.fields().stream().map(f -> f[0]).toList());
        Value friend = (Value) value.fields().get(2)[1];
        Value again = (Value) friend.fields().get(2)[1];
        assertEquals(true, again.cycle());
        assertNull(again.fields());
        // 同一个对象出现两次，但不是上下级，都要展开
        assertNotNull(ValueConverter.full(List.of(a, a), false).items().get(1).fields());
    }

    @Test
    void 集合包含自己() {
        List<Object> self = new ArrayList<>();
        self.add(self);
        assertEquals("循环引用", ValueConverter.full(self, false).items().get(0).omitted());
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("me", map);
        assertEquals("循环引用", ValueConverter.full(map, false).entries().get(0)[1].omitted());
    }

    @Test
    void 只读取公开的getter_单个失败不影响其他() {
        Value value = ValueConverter.full(new Mixed(), false);
        assertEquals(List.of("URL", "active", "broken", "ok"), value.fields().stream().map(f -> f[0]).toList());
        assertEquals("{\"kind\":\"error\",\"text\":\"java.lang.IllegalStateException: 坏了\"}", Json.write(value.fields().get(2)[1]));
        assertTrue(value.text().contains("broken=读取失败"));
    }

    @Test
    void 敏感字段() {
        String json = full(new Account("admin", "p1", "k1", 3, "普通的键"));
        assertFalse(json.contains("p1") || json.contains("k1"), json);
        assertTrue(json.contains("password=******") && json.contains("apiKey=******"), json);
        assertTrue(json.contains("tokenCount=3") && json.contains("key=普通的键"), json);
        assertFalse(full(Map.of("db.password", "p1")).contains("p1"));
        assertFalse(full(Map.of("secret", List.of("p1"))).contains("p1"));
    }

    @Test
    void map() {
        Map<Object, Object> map = new LinkedHashMap<>();
        map.put("语文", 90);
        map.put(null, null);
        Value value = ValueConverter.full(map, false);
        assertEquals("Map · 2 项", value.text());
        assertEquals("[{\"kind\":\"simple\",\"type\":\"String\",\"text\":\"语文\"},{\"kind\":\"simple\",\"type\":\"int\",\"text\":\"90\"}]",
                Json.write(value.entries().get(0)));
    }

    @Test
    void 真实的CompositeData和TabularData() throws Exception {
        var server = ManagementFactory.getPlatformMBeanServer();
        Value usage = ValueConverter.full(server.getAttribute(new ObjectName("java.lang:type=Memory"), "HeapMemoryUsage"), false);
        assertEquals("MemoryUsage", usage.type());
        assertEquals(List.of("committed", "init", "max", "used"), usage.fields().stream().map(f -> f[0]).toList());
        Value properties = ValueConverter.full(server.getAttribute(new ObjectName("java.lang:type=Runtime"), "SystemProperties"), true);
        assertEquals("map", properties.kind());
        assertTrue(properties.entries().stream().anyMatch(e -> e[0].text().equals("java.version") && e[1].text().equals(System.getProperty("java.version"))));
    }

    @Test
    void 摘要只保留长文本的开头() {
        Value value = summary("x".repeat(1000));
        assertEquals("x".repeat(200) + "…", value.text());
        assertEquals(1000, value.length());
        assertNull(summary("x".repeat(200)).length());
        assertTrue(summary(List.of("y".repeat(10_000))).text().length() < 100);
        assertEquals(1000, ValueConverter.full("x".repeat(1000), false).text().length());
    }

    @Test
    void 数量和层级上限() {
        Value value = ValueConverter.full(IntStream.range(0, 6000).boxed().toList(), false);
        assertEquals(6000, value.size());
        assertEquals(5000, value.items().size());
        Object nested = "底";
        for (int i = 0; i < 12; i++) nested = Collections.singletonList(nested);
        Value v = ValueConverter.full(nested, false);
        for (int i = 0; i < 10; i++) v = v.items().get(0);
        assertNull(v.items());
        assertNull(v.omitted());
    }

    @Test
    void 总大小上限() {
        List<String> rows = Collections.nCopies(100, "中".repeat(100_000));
        Value value = ValueConverter.full(rows, false);
        assertTrue(value.items().size() < 20);
        assertNotNull(value.omitted());
        int bytes = Json.write(value).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        assertTrue(bytes < ValueConverter.MAX_SIZE * 1.1 && bytes > ValueConverter.MAX_SIZE * 0.8, "实际 " + bytes);

        Value text = ValueConverter.full("x".repeat(ValueConverter.MAX_SIZE * 2), false);
        assertEquals(ValueConverter.MAX_SIZE * 2, text.length());

        // 每个用户都不大，层层展开后才超过
        List<List<User>> many = Collections.nCopies(5000, Collections.nCopies(5000, new User("a", 1)));
        bytes = Json.write(ValueConverter.full(many, false)).length();
        assertTrue(bytes < ValueConverter.MAX_SIZE * 4, "实际 " + bytes);
    }
}
