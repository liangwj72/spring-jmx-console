package it;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Configuration;

import com.liangwj.spring.jmxConsole.JmxConsoleLifecycle;

/** 主项目的 classpath 中没有 Servlet 时，组件照常启动 */
class PlainAppTest {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class PlainApp {
    }

    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    private HttpResponse<String> send(int port, String method, String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void 没有Servlet时照常启动() throws Exception {
        assertEquals(System.getProperty("expected-boot-version"), SpringBootVersion.getVersion());
        assertThrows(ClassNotFoundException.class, () -> Class.forName("jakarta.servlet.Filter"));
        try (var context = new SpringApplicationBuilder(PlainApp.class).run("--spring-jmx-console.port=0",
                "--spring-jmx-console.address=127.0.0.1", "--spring-jmx-console.password=test-password")) {
            int port = context.getBean(JmxConsoleLifecycle.class).getPort();
            assertTrue(port > 0);
            assertEquals(204, send(port, "POST", "/api/login", "{\"username\":\"admin\",\"password\":\"test-password\"}").statusCode());
            String session = send(port, "GET", "/api/session", "").body();
            assertTrue(session.contains("\"requestLogUnavailable\":\"主项目不是 Servlet 类型的 Web 项目\""), session);
            assertEquals(404, send(port, "GET", "/api/requests?after=0", "").statusCode());
            assertEquals(200, send(port, "GET", "/api/summary", "").statusCode());
        }
    }
}
