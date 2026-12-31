# Spring JMX Console 集成测试

[English](README.md) | 简体中文

用打好的组件 jar 启动真实的 Spring Boot 应用做测试，可以切换 Spring Boot 版本。不发布。

| 模块 | 主项目的类型 |
|---|---|
| `java-backend-test` | 使用 `spring-boot-starter-web`，以 Servlet 和非 Web 两种方式启动 |
| `java-backend-test-plain` | 只有 `spring-boot-starter`，classpath 中没有 Servlet |

## 运行

需要 JDK 17 以上和 Maven。两个模块都依赖 `java-backend`，要先把它安装到本地 Maven 仓库，修改组件后也要重新安装。在**仓库根目录**执行：

```bash
mvn -f java-backend clean install
mvn -f java-backend-test clean package
mvn -f java-backend-test-plain clean package
```

- 默认使用 Spring Boot 3.5.16，用 `-Dspring-boot.version=4.2.1` 切换
- 用全部支持的版本运行：`./test-all.sh`，会自动安装组件
- 在根目录执行 `mvn clean package` 时，也会用默认版本运行这两个模块，不需要先安装组件
- 不要用 `mvn test`：测试在 `package` 阶段运行，这样测试的才是打好的 jar
