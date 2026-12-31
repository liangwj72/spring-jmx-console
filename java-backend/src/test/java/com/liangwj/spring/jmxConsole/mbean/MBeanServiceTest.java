package com.liangwj.spring.jmxConsole.mbean;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Map;

import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.MXBean;
import javax.management.Notification;
import javax.management.NotificationBroadcasterSupport;
import javax.management.ObjectName;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import com.liangwj.spring.jmxConsole.TestClock;
import com.liangwj.spring.jmxConsole.http.ApiException;

class MBeanServiceTest {

    enum Level {
        LOW, HIGH
    }

    public interface SampleMBean {
        int getAge();

        void setAge(int age);

        String getBroken();

        List<Long> getIds();

        void setIds(List<Long> ids);

        void setPassword(String password);

        String hello(String name);

        String hello(String[] names);

        void fail();
    }

    public static class Sample extends NotificationBroadcasterSupport implements SampleMBean {
        private int age = 1;

        public int getAge() {
            return age;
        }

        public void setAge(int age) {
            if (age < 0) throw new IllegalArgumentException("年龄不能是负数");
            this.age = age;
        }

        public String getBroken() {
            throw new IllegalStateException("数据库已关闭");
        }

        public List<Long> getIds() {
            return List.of(1L);
        }

        public void setIds(List<Long> ids) {
        }

        public void setPassword(String password) {
        }

        public String hello(String name) {
            return "你好 " + name;
        }

        public String hello(String[] names) {
            return "你们好 " + names.length;
        }

        public void fail() {
            throw new IllegalArgumentException("演示用的异常");
        }

        void send(String message, Object data) {
            Notification n = new Notification("test.type", this, 7, 1000, message);
            n.setUserData(data);
            sendNotification(n);
        }
    }

    @MXBean
    public interface Settings {
        List<String> getNames();

        void setNames(List<String> names);

        Level getLevel();

        void setLevel(Level level);

        Map<String, Integer> getLimits();
    }

    public static class SettingsImpl implements Settings {
        private List<String> names = List.of("a");
        private Level level = Level.LOW;

        public List<String> getNames() {
            return names;
        }

        public void setNames(List<String> names) {
            this.names = names;
        }

        public Level getLevel() {
            return level;
        }

        public void setLevel(Level level) {
            this.level = level;
        }

        public Map<String, Integer> getLimits() {
            return Map.of("max", 5);
        }
    }

    private static final String NAME = "test:type=Sample";
    private final MBeanServer server = MBeanServerFactory.newMBeanServer();
    private final MBeanService service = new MBeanService(server);
    private final Sample sample = new Sample();
    private final TestClock clock = new TestClock();
    private final NotificationService notifications = new NotificationService(server, service, clock);

    @BeforeEach
    void register() throws Exception {
        server.registerMBean(sample, new ObjectName(NAME));
        server.registerMBean(new SettingsImpl(), new ObjectName("test:type=Settings"));
    }

    private static void assertError(int status, String code, String message, org.junit.jupiter.api.function.Executable run) {
        ApiException e = assertThrows(ApiException.class, run);
        assertEquals(status, e.status());
        assertEquals(code, e.code());
        assertTrue(e.getMessage().contains(message), e.getMessage());
    }

    @Test
    void 列表和元数据() {
        assertEquals(List.of("JMImplementation:type=MBeanServerDelegate", "test:type=Sample", "test:type=Settings"),
                service.list().stream().map(MBeanSummary::name).toList());
        assertTrue(service.list().get(0).builtin());
        MBeanSummary summary = service.list().get(1);
        assertFalse(summary.builtin());
        assertEquals(4, summary.attributeCount());
        assertEquals(3, summary.operationCount());
        assertEquals("", summary.description());

        MBeanDetail detail = service.detail(NAME);
        var ids = detail.attributes().stream().filter(a -> a.name().equals("Ids")).findFirst().orElseThrow();
        assertNull(ids.editor());
        assertTrue(ids.notEditableReason().startsWith("元素类型未知"));
        var password = detail.attributes().stream().filter(a -> a.name().equals("Password")).findFirst().orElseThrow();
        assertTrue(password.writable() && !password.readable());
        assertNull(detail.attributes().stream().filter(a -> a.name().equals("Broken")).findFirst().orElseThrow().notEditableReason());
    }

    @Test
    void 不存在() {
        for (String name : new String[] { "no:type=x", "不正确的名字", "test:*", "" }) {
            assertError(404, "MBEAN_NOT_FOUND", "MBean 不存在", () -> service.detail(name));
        }
        assertError(404, "ATTRIBUTE_NOT_FOUND", "None", () -> service.readValue(NAME, "None"));
        assertError(404, "OPERATION_NOT_FOUND", "hello(int)", () -> service.invoke(NAME, "hello", List.of("int"), List.of(new JsonPrimitive("1"))));
    }

    @Test
    void 逐个读取属性() {
        Map<String, Value> values = service.readAttributes(NAME);
        assertEquals("1", values.get("Age").text());
        assertEquals("java.lang.IllegalStateException: 数据库已关闭", values.get("Broken").text());
        assertEquals("error", service.readValue(NAME, "Broken").kind());
        assertFalse(values.containsKey("Password"));
    }

    @Test
    void 修改属性() {
        service.setAttribute(NAME, "Age", new JsonPrimitive("8"));
        assertEquals(8, sample.age);
        assertError(400, "INVALID_VALUE", "超出 int", () -> service.setAttribute(NAME, "Age", new JsonPrimitive("99999999999")));
        assertError(500, "ATTRIBUTE_FAILED", "java.lang.IllegalArgumentException: 年龄不能是负数",
                () -> service.setAttribute(NAME, "Age", new JsonPrimitive("-1")));
        assertError(400, "NOT_EDITABLE", "Ids", () -> service.setAttribute(NAME, "Ids", JsonNull.INSTANCE));
        assertError(400, "NOT_EDITABLE", "Broken", () -> service.setAttribute(NAME, "Broken", new JsonPrimitive("x")));
    }

    @Test
    void MXBean的元素类型已知() {
        String name = "test:type=Settings";
        var array = new com.google.gson.JsonArray();
        array.add("x");
        array.add("y");
        service.setAttribute(name, "Names", array);
        assertEquals("列表 · 2 项：x, y", service.readAttributes(name).get("Names").text());
        service.setAttribute(name, "Level", new JsonPrimitive("HIGH"));
        assertEquals("HIGH", service.readAttributes(name).get("Level").text());
        assertError(400, "INVALID_VALUE", "NONE", () -> service.setAttribute(name, "Level", new JsonPrimitive("NONE")));
        Value limits = service.readValue(name, "Limits");
        assertEquals("max", limits.entries().get(0)[0].text());
        assertEquals("5", limits.entries().get(0)[1].text());
    }

    @Test
    void 调用操作_区分重载() {
        assertEquals("你好 张三", service.invoke(NAME, "hello", List.of("java.lang.String"), List.of(new JsonPrimitive("张三"))).value().text());
        var names = new com.google.gson.JsonArray();
        names.add("a");
        assertEquals("你们好 1", service.invoke(NAME, "hello", List.of("java.lang.String[]"), List.<JsonElement>of(names)).value().text());
        assertError(500, "OPERATION_FAILED", "java.lang.IllegalArgumentException: 演示用的异常", () -> service.invoke(NAME, "fail", List.of(), List.of()));
        assertError(400, "INVALID_VALUE", "数量", () -> service.invoke(NAME, "hello", List.of("java.lang.String"), List.of()));
    }

    @Test
    void 所有JVM自带的MBean都能读取() {
        MBeanService platform = new MBeanService(ManagementFactory.getPlatformMBeanServer());
        for (MBeanSummary m : platform.list()) {
            assertTrue(m.builtin(), m.name());
            MBeanDetail detail = platform.detail(m.name());
            assertEquals(m.attributeCount(), detail.attributes().size());
            platform.readAttributes(m.name());
        }
        assertNull(platform.invoke("java.lang:type=Memory", "gc", List.of(), List.of()).value());
    }

    @Test
    void 不能从自带的MBean看到密码() {
        MBeanService platform = new MBeanService(ManagementFactory.getPlatformMBeanServer());
        System.setProperty("test.password", "绝密 内容");
        try {
            Value properties = platform.readValue("java.lang:type=Runtime", "SystemProperties");
            String text = com.liangwj.spring.jmxConsole.json.Json.write(properties);
            assertTrue(text.contains("test.password"));
            assertFalse(text.contains("绝密"));
            String dump = platform.invoke("com.sun.management:type=DiagnosticCommand", "vmSystemProperties", List.of(), List.of()).value().text();
            assertTrue(dump.contains("test.password=******"), dump);
        } finally {
            System.clearProperty("test.password");
        }
    }

    // ---------- 通知 ----------

    @Test
    void 订阅后按编号增量读取() {
        sample.send("订阅之前", null);
        String id = notifications.subscribe(NAME);
        sample.send("一", null);
        sample.send("二", Map.of("a", 1));
        var records = notifications.poll(id, 0);
        assertEquals(List.of("一", "二"), records.stream().map(r -> r.message()).toList());
        assertNull(records.get(0).userData());
        assertEquals("Map · 1 项", records.get(1).userData().text());
        assertEquals("7", records.get(1).sequence());
        assertEquals(NAME, records.get(1).source());
        assertEquals(List.of("二"), notifications.poll(id, records.get(0).id()).stream().map(r -> r.message()).toList());
        notifications.unsubscribe(id);
        assertError(404, "SUBSCRIPTION_NOT_FOUND", "订阅不存在", () -> notifications.poll(id, 0));
    }

    @Test
    void 通知的条数和大小有上限() {
        String id = notifications.subscribe(NAME);
        for (int i = 0; i < 250; i++) sample.send("n" + i, null);
        var records = notifications.poll(id, 0);
        assertEquals(200, records.size());
        assertEquals("n50", records.get(0).message());
        for (int i = 0; i < 50; i++) sample.send("大", "x".repeat(1024 * 1024));
        records = notifications.poll(id, 0);
        assertTrue(records.size() <= 5, "实际 " + records.size());
        assertNotNull(records.get(0).userData().length());
    }

    @Test
    void 五分钟没有读取则取消() throws Exception {
        String id = notifications.subscribe(NAME);
        clock.forward(java.time.Duration.ofMinutes(5));
        notifications.poll(id, 0);
        clock.forward(java.time.Duration.ofMinutes(5).plusMillis(1));
        sample.send("没有人看", null);
        assertError(404, "SUBSCRIPTION_NOT_FOUND", "订阅不存在", () -> notifications.poll(id, 0));
    }

    @Test
    void 订阅数量有上限_MBean注销后提示() throws Exception {
        for (int i = 0; i < 19; i++) notifications.subscribe(NAME);
        String last = notifications.subscribe(NAME);
        assertError(429, "TOO_MANY_SUBSCRIPTIONS", "20", () -> notifications.subscribe(NAME));
        assertError(400, "NOT_SUPPORTED", "不支持通知", () -> {
            notifications.unsubscribe(last);
            notifications.subscribe("test:type=Settings");
        });
        String id = notifications.subscribe(NAME);
        server.unregisterMBean(new ObjectName(NAME));
        assertError(404, "MBEAN_NOT_FOUND", "已被注销", () -> notifications.poll(id, 0));
        notifications.close();
    }
}
