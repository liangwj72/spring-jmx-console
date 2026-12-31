# Spring JMX Console 演示项目

[English](README.md) | 简体中文

一个普通的 Spring Boot Web 应用，通过 Maven 依赖引入 `java-backend`。它有两个用途：

- 作为接入示例
- 开发时在真实的主项目环境中验证组件

## 构建

需要 JDK 17 以上、Maven 和 Node.js 22.12 以上。demo 依赖 `java-backend` 的 jar，以下命令都在**仓库根目录**执行，任选一种：

```bash
# 同时构建组件和 demo，不需要先构建其他模块
mvn clean package -pl demo -am

# 只构建 demo，要先把组件安装到本地 Maven 仓库
mvn -f java-backend clean install
mvn -f demo clean package
```

提示找不到 `com.liangwj:spring-jmx-console` 时，说明组件还没有安装。组件修改后要重新安装，否则用的是旧的 jar。

## 启动

构建后运行 jar：

```bash
java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

也可以不打包，直接从源码启动。同样要先安装组件：

```bash
mvn -f demo spring-boot:run
```

在 IDE 中运行 `demo.Application` 也可以。

应用会持续运行，按 `Ctrl+C` 停止。

| 地址 | 说明 |
|---|---|
| http://localhost:8080 | 演示项目首页 |
| http://localhost:8080/api/demo | 演示接口 |
| http://localhost:8080/api/slow?ms=3000 | 慢接口，用于查看接口记录 |
| http://localhost:8080/api/async?ms=1000 | 异步返回的接口 |
| http://localhost:8080/api/error | 总是失败的接口 |
| http://localhost:8080/swagger-ui/index.html | 演示项目的接口文档 |
| http://localhost:60080 | JMX 控制台，只允许本机访问，账号 `admin`，密码 `demo-password` |

端口被占用时，用环境变量修改：

```bash
HTTP_PORT=18080 JMX_CONSOLE_PORT=16080 java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

密码用环境变量 `JMX_CONSOLE_PASSWORD` 修改。

## 代码说明

- `demo.Application`：启动类
- `demo.api`：演示接口
- `demo.mbean`：演示 MBean，三种写法各一个：`UserService` 用 Spring 注解，`Settings` 实现 `MXBean` 接口，`CacheManager` 实现 `DynamicMBean`。另有 `ThreadDemo`，可以在控制台中执行它的操作来制造死锁和 CPU 占用
- `application-no-jmx-console.yml`：不启用控制台的例子，启动时加上 `--spring.profiles.active=no-jmx-console`

`demo.mbean` 的名称和初始数据与前端的模拟后端相同，前端的浏览器测试会用它们检查真实后端（`npm run e2e:demo`），修改时要一起改 `frontend/src/api/mock.ts`。

## 待完成

- `/api/demo` 接收 `message` 参数，返回 `输入内容是: ` 加上 `message`
