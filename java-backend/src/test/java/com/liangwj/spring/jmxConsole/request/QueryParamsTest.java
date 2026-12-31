package com.liangwj.spring.jmxConsole.request;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class QueryParamsTest {

    private static List<List<String>> parse(String raw) {
        QueryParams result = QueryParams.parse(raw);
        assertFalse(result.truncated());
        return result.params();
    }

    @Test
    void 解码并保留顺序和重复的参数() {
        assertEquals(List.of(List.of("q", "无线 键盘"), List.of("tag", "a=b"), List.of("tag", ""), List.of("flag", "")),
                parse("q=%E6%97%A0%E7%BA%BF+%E9%94%AE%E7%9B%98&&tag=a=b&tag=&flag"));
        assertEquals(List.of(), parse(null));
        assertEquals(List.of(), parse(""));
        assertEquals(List.of(List.of("a", "%zz"), List.of("b", "%")), parse("a=%zz&b=%"));
    }

    @Test
    void 脱敏() {
        assertEquals(List.of(List.of("accessToken", "******"), List.of("password", "******"), List.of("token", "")),
                parse("accessToken=abc&%70assword=x%20y&token="));
        assertEquals(List.of(List.of("redirect", "https://a.com/cb?x=1&token=******#y")),
                parse("redirect=https%3A%2F%2Fa.com%2Fcb%3Fx%3D1%26token%3Dabc%23y"));
        assertEquals(List.of(List.of("url", "redis://user:******@host/0")), parse("url=redis://user:pw@host/0"));
    }

    @Test
    void 长度上限() {
        int max = QueryParams.MAX_LENGTH;
        assertFalse(QueryParams.parse("a=" + "x".repeat(max - 1)).truncated());
        QueryParams cut = QueryParams.parse("a=" + "x".repeat(max) + "&b=1");
        assertTrue(cut.truncated());
        assertEquals(List.of(List.of("a", "x".repeat(max - 1))), cut.params());
        assertTrue(QueryParams.parse("a=" + "x".repeat(max - 1) + "&b=1").truncated());
        // 截断后仍然脱敏
        assertEquals("******", QueryParams.parse("token=" + "x".repeat(max * 2)).params().get(0).get(1));
        QueryParams nested = QueryParams.parse("u=?token=" + "x".repeat(max * 2));
        assertEquals("?token=******", nested.params().get(0).get(1));
    }

    @Test
    void 参数个数上限() {
        QueryParams result = QueryParams.parse("a&".repeat(QueryParams.MAX_COUNT + 1));
        assertTrue(result.truncated());
        assertEquals(QueryParams.MAX_COUNT, result.params().size());
    }

    /** 脱敏在主项目的请求线程中执行，恶意构造的参数不能让它变慢 */
    @Test
    void 特殊的长参数不会变慢() {
        for (String unit : new String[] { "key", "://", "://a:", "-key ", "key=", "a:" }) {
            String text = unit.repeat(100_000 / unit.length());
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
                QueryParams.parse("a=" + text);
                QueryParams.parse(text);
                com.liangwj.spring.jmxConsole.mbean.Redactor.scanParam("=" + text);
            }, unit);
        }
    }

    @Test
    void 地址() {
        assertEquals("/a/b", RequestRecorder.cleanPath("/a;jsessionid=ABC/b;x=1"));
        assertEquals("/订单/a+b c", RequestRecorder.cleanPath("/%E8%AE%A2%E5%8D%95/a+b%20c"));
        assertEquals("/a%zz", RequestRecorder.cleanPath("/a%zz"));
    }
}
