# Spring JMX Console

[English](README.md) | 简体中文

Web 版的 jconsole：在 Spring Boot 项目中引入一个依赖，就能在浏览器里查看和操作 MBean。它监听独立端口，不占用主项目的端口。

## 起源:
jconsole 是一个非常好用的工具，可以方便的查看虚拟机的各种状态，并且可以查看和调用 mbean，查找死锁。但是这个工具基本不可能在部署环境中使用，特别是现在的项目都是部署在 k8s 中的，jconsole 如果要连接到一个容器，配置起来非常麻烦，还有安全风险，几乎是不可能的任务，所以本项目的思路就是：将 jconsole 的所有功能变成一个独立 spring 插件，目前绝大部分的 java 项目都是 spring 的，然后通过 web 界面使用，这样可以极大降低使用门槛。

所以这个插件应该有以下特点:
- 所有的 java 项目，只要是用 springboot 的，就可以使用这个插件。
- 兼容大部分的 springboot ，使用简单，只需要引入依赖包，修改一下配置文件就可以使用
- 独立一个监听的端口，不能影响原始项目
- 无状态：也不会在硬盘产生任何文件。避免影响原始项目
- 有最简单的安全机制，可以通过配置文件配置配置登录用的账号和密码



## 项目组成

| 目录                                   | 说明                                 |
|----------------------------------------|--------------------------------------|
| [java-backend](java-backend/README_CN.md) | 后端组件，最终交付的 jar             |
| [java-backend-test](java-backend-test/README_CN.md) | 用各个 Spring Boot 版本测试组件 |
| [java-backend-test-plain](java-backend-test/README_CN.md) | 测试主项目中没有 Servlet 的情况 |
| [frontend](frontend/README_CN.md)         | Vue 前端，构建产物打包进后端 jar     |
| [demo](demo/README_CN.md)                 | 演示项目，像真实的主项目一样引入组件 |

依赖关系：`frontend` 的构建产物 → `java-backend` 的 jar → `demo` 和两个测试模块

用 Claude Code 开发本项目时，可用的 skill 见 [skill 使用说明](docs/skill使用说明.md)。

## 快速开始

需要 JDK 17 以上、Maven 和 Node.js 22.12 以上，在根目录执行：

```bash
mvn clean package
java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

启动后访问：

- 演示项目：http://localhost:8080
- 控制台：http://localhost:60080 ，账号 `admin`，密码 `demo-password`

## 构建

在根目录执行 `mvn clean package` 会按依赖顺序构建全部模块并运行测试，不需要先单独构建任何一个。前端也会自动构建。

只构建某个模块时，在根目录执行：

| 模块 | 命令 | 需要先构建 |
|---|---|---|
| frontend | `cd frontend && npm install && npm run build` | 无 |
| java-backend | `mvn -f java-backend clean install` | 无，会自动构建 `frontend` |
| java-backend-test | `mvn -f java-backend-test clean package` | `java-backend` |
| java-backend-test-plain | `mvn -f java-backend-test-plain clean package` | `java-backend` |
| demo | `mvn -f demo clean package` | `java-backend` |

- 单独构建后三个模块时，Maven 从本地仓库读取组件，所以要先执行 `java-backend` 的 `install`。组件修改后也要重新 `install`，否则用的是旧的 jar
- 只改后端时，可以加上 `-Dskip.frontend=true` 跳过前端，这样构建的 jar 中没有页面
- `./test-all.sh` 用全部支持的 Spring Boot 版本运行测试，会自动安装组件

根目录的 `pom.xml` 只负责一起构建各个模块，不是它们的 parent。

## 在自己的项目中使用

支持 JDK 17 以上、Spring Boot 3.0 以上（包括 4.x）。组件还没有发布到 Maven 中央仓库，先安装到本地仓库：

```bash
mvn -f java-backend clean install
```

在主项目中引入依赖：

```xml
<dependency>
    <groupId>com.liangwj</groupId>
    <artifactId>spring-jmx-console</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

然后在 `application.yml` 中配置：

```yaml
spring:
    jmx:
        enabled: true   # 必须开启，否则看不到项目自己的 MBean

spring-jmx-console:
    port: 60080
    username: admin
    password: ${JMX_CONSOLE_PASSWORD}   # 必须设置，否则控制台不启动
    request-log:                        # 接口记录，以下都可以省略
        enabled: true
        max-size: 1000
        exclude: [/actuator/**]         # 不记录的地址，不含 context path
```

- `spring.jmx.enabled` 在 Spring Boot 中默认为 `false`。不开启时控制台仍能显示 JVM 的数据，但用 `@ManagedResource` 标注的 MBean 不会注册，也就无法查看
- 操作的参数名显示为 `p1` 时，编译主项目时要加 `-parameters`。使用 `spring-boot-starter-parent` 时默认已加
- 没有设置密码，或引用的环境变量不存在时，控制台只在日志中说明原因，不影响主项目运行
- 默认监听所有 IP，用 `address` 限制。k8s 中不要通过 Service 或 ingress 暴露，用 `kubectl port-forward` 连接指定的 Pod
- 接口记录只支持 Servlet 类型的 Web 项目，其他项目中不显示它的入口

全部配置项和安全说明见[功能设计](docs/功能设计.md)第 7 节。
