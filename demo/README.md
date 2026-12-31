# Spring JMX Console 演示项目

一个普通的 Spring Boot Web 应用，通过 Maven 依赖引入 `java-backend`。它有两个用途：

- 作为接入示例
- 开发时在真实的主项目环境中验证组件

## 运行

需要 JDK 17、Maven 和 Node.js 22.12 以上，在**仓库根目录**执行，会同时构建组件和演示项目：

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
| http://localhost:60080 | JMX 控制台，只允许本机访问，账号 `admin`，密码 `demo-password` |

端口被占用时，用环境变量修改：

```bash
HTTP_PORT=18080 JMX_CONSOLE_PORT=16080 java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

## 代码说明

- `demo.Application`：启动类
- `demo.api`：演示接口
- `demo.mbean`：演示 MBean，三种写法各一个：`UserService` 用 Spring 注解，`Settings` 实现 `MXBean` 接口，`CacheManager` 实现 `DynamicMBean`。另有 `ThreadDemo`，可以在控制台中执行它的操作来制造死锁和 CPU 占用

`demo.mbean` 的名称和初始数据与前端的模拟后端相同，前端的浏览器测试会用它们检查真实后端（`npm run e2e:demo`），修改时要一起改 `frontend/src/api/mock.ts`。
- `application-no-jmx-console.yml`：不启用控制台的例子，启动时加上 `--spring.profiles.active=no-jmx-console`

## 待完成

- `/api/demo` 接收 `message` 参数，返回 `输入内容是: ` 加上 `message`
- 慢接口
