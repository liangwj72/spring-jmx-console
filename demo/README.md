# Spring JMX Console 演示项目

> 目前不能构建：代码仍依赖旧组件的类，要等 `java-backend` 重写后再调整。下面的 JMX Console 接口文档地址和 `Forever` 对 60080 端口的请求也属于旧方案。

一个普通的 Spring Boot Web 应用，通过 Maven 依赖引入 `java-backend`。它有两个用途：

- 作为接入示例
- 开发时在真实的主项目环境中验证组件

## 运行

需要 JDK 17 和 Maven，在**仓库根目录**执行，会同时构建组件和演示项目：

```bash
mvn clean package
java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

应用会持续运行，按 `Ctrl+C` 停止。

| 地址 | 说明 |
|---|---|
| http://localhost:8080 | 演示项目首页 |
| http://localhost:8080/api/demo | 演示接口 |
| http://localhost:8080/swagger-ui/index.html | 演示项目的接口文档 |
| http://localhost:60080/swagger-ui/index.html | JMX Console 的接口文档 |

端口被占用时，用环境变量修改：

```bash
HTTP_PORT=18080 JMX_CONSOLE_PORT=16080 java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

## 代码说明

- `demo.Application`：启动类
- `demo.api`：演示接口和演示 MBean
- `demo.tests`：启动后自动执行的测试器。默认的 `Forever` 会请求两个端口的 `/v3/api-docs`，然后保持运行。新增测试器时继承 `BaseTester`，启动时把类名作为第一个参数传入

## 待完成

- `/api/demo` 接收 `message` 参数，返回 `输入内容是: ` 加上 `message`
- `DemoMBean` 目前是空的，需要添加读写属性、只读属性和操作
- `application-no-jmx-console.yml` 用于演示不启用组件的情况，但目前会启动失败：`ServerStartedListener` 和 `BaseTester` 强制依赖了组件的 Bean
