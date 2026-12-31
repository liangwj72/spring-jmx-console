package it;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 模拟主项目。main 用于在另一个 JVM 中以非 Web 方式运行 */
@Configuration(proxyBeanMethods = false)
@EnableAutoConfiguration
public class TestApp {

    @Bean
    Counter counter() {
        return new Counter();
    }

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(TestApp.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.run(args);
        System.out.println("main 结束");
    }
}
