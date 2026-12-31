# Spring JMX Console

jconsole的web版

## 流程
- 本项目的 META-INF/spring/imports 定义了启动的类
- 主项目通过 `@EnableAutoConfiguration` 启动组件

## 配置例子
主项目的 `application.yml` 有以下配置时，启动本组件

```yaml
spring-jmx-console:
    port: 60080 # 监听的端口

```
对应的class是: `com.liangwj.spring.jmxConsole.JmxConsoleProperties`

## 目录说明
- java-backend: java的 spring 插件
- frontend: 前端项目，最后编译的结果输出到 java-backend 项目中，一起打包到 jar 文件
- demo : 测试项目