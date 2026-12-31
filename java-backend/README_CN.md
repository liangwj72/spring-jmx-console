# Spring JMX Console 后端组件

[English](README.md) | 简体中文

最终交付的 jar，由主项目通过 Maven 依赖引入，不能独立运行。引入和配置方法见[根目录的说明](../README_CN.md#在自己的项目中使用)，想直接查看效果时运行 [demo](../demo/README_CN.md)。

## 构建

需要 JDK 17 以上、Maven 和 Node.js 22.12 以上。不需要先构建其他模块：会自动执行 `npm ci` 和 `npm run build`，把 `frontend` 的产物放进 jar。

在**仓库根目录**执行：

```bash
mvn -f java-backend clean install                       # 构建、运行单元测试，并安装到本地 Maven 仓库
mvn -f java-backend clean install -Dskip.frontend=true  # 跳过前端，不需要 Node.js，jar 中没有页面
```

其他模块和本机的其他项目从本地仓库读取组件，所以用 `install`。跳过前端的 jar 也会覆盖本地仓库中的那一份，需要页面时要重新完整构建。

## 代码说明

| 包         | 内容                                             |
|------------|--------------------------------------------------|
| 根包       | 自动配置，启动和停止控制台                       |
| `config`   | 配置项                                           |
| `http`     | HTTP 服务、路由、登录和只读检查                  |
| `api`      | 各个接口                                         |
| `security` | 登录会话和登录限速                               |
| `jvm`      | 概览、内存、线程和定时采样                       |
| `mbean`    | MBean 的读写、值的转换、通知、脱敏               |
| `request`  | 接口记录                                         |
| `json`     | JSON 读写。Gson 在打包时改了包名，不与主项目冲突 |

设计说明见[功能设计](../docs/功能设计.md)。与 Spring Boot 版本有关的测试在 [java-backend-test](../java-backend-test/README_CN.md)。
