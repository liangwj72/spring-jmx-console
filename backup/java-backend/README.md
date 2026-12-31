# Spring JMX Console 后端

Spring Boot 组件，为主项目提供查看和操作 MBean 的 HTTP 接口。它不能独立运行，需要由主项目引入；想直接看效果，请运行 [demo](../demo/README.md)。

## 接入

需要 Java 17、Spring Boot 3.5。

1. 组件尚未发布到 Maven 仓库，先安装到本地：

   ```bash
   mvn install
   ```

2. 在主项目中添加依赖：

   ```xml
   <dependency>
       <groupId>com.liangwj</groupId>
       <artifactId>spring-jmx-console</artifactId>
       <version>0.0.1-SNAPSHOT</version>
   </dependency>
   ```

3. 在主项目的 `application.yml` 中配置端口。**不配置 `port`，组件就不会启动**：

   ```yaml
   spring-jmx-console:
       port: 60080
   ```

启动后访问 http://localhost:60080/swagger-ui/index.html 。

> **安全提示**：接口没有登录校验，能访问该端口的人都可以修改 MBean 属性、调用 MBean 方法。请不要把端口暴露到公网。

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/mbean/list` | 获取所有 MBean |
| POST | `/api/mbean/detail` | 获取一个 MBean 的详情 |
| POST | `/api/mbean/changeAttr` | 修改属性 |
| POST | `/api/mbean/invokeOpt` | 调用方法 |
| GET | `/api/runtime/os_info` | 操作系统和虚拟机信息 |
| GET | `/api/runtime/history` | 操作系统和 JVM 的历史曲线数据 |
| GET | `/health` | 健康检查 |
| GET | `/v3/api-docs` | OpenAPI 文档 |

## 工作方式

- 主项目通过 Spring Boot 自动配置加载 `JmxConsoleAutoConfiguration`
- `JmxConsoleServer` 在独立端口上启动一个内嵌 Tomcat，组件的 Controller 只注册在这里，不会出现在主项目端口
- 组件会在主项目中注册一个拦截器，统计主项目接口的调用次数和耗时
- OpenAPI 文档由 `OpenApiController` 生成，只包含组件自己的接口，不与主项目的 SpringDoc 冲突

## 开发

```bash
mvn test       # 编译并运行单元测试（目前还没有用例）
mvn package    # 打包
```

单元测试放在 `src/test/java`。需要在真实主项目中验证时，使用 [demo](../demo/README.md)。

## 已知问题

- 组件端口会返回主项目的静态资源，例如主项目的 `/index.html`
- `/v3/api-docs` 没有输出 POST 接口的请求体
- 查询不存在的 MBean 时返回 200 和 `{"info":null}`
