package it;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.liangwj.spring.jmxConsole.JmxConsoleLifecycle;

/** 启动主项目和访问控制台的方法 */
abstract class ConsoleTestBase {

    static final String PASSWORD = "test-password";

    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    static ConfigurableApplicationContext run(WebApplicationType type, String... args) {
        List<String> all = new ArrayList<>(List.of("--server.port=0", "--spring.application.name=测试应用"));
        all.addAll(List.of(args));
        return new SpringApplicationBuilder(TestApp.class).web(type).run(all.toArray(String[]::new));
    }

    static String[] console(String... more) {
        return consoleOnPort("0", more);
    }

    /** 同一个参数不能传两次，Spring 会用逗号合并它们的值 */
    static String[] consoleOnPort(String port, String... more) {
        List<String> all = new ArrayList<>(List.of("--spring-jmx-console.port=" + port, "--spring-jmx-console.address=127.0.0.1",
                "--spring-jmx-console.password=" + PASSWORD));
        all.addAll(List.of(more));
        return all.toArray(String[]::new);
    }

    static int port(ConfigurableApplicationContext context) {
        return context.getBean(JmxConsoleLifecycle.class).getPort();
    }

    HttpResponse<String> get(int port, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send("POST", port, path, body);
    }

    HttpResponse<String> send(String method, int port, String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> login(int port, String password) throws Exception {
        return post(port, "/api/login", "{\"username\":\"admin\",\"password\":\"" + password + "\"}");
    }
}
