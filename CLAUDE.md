# Spring JMX Console

Web 版 jconsole。它是一个 Spring Boot **组件**（不能独立运行），由主项目引入后，在独立端口上提供 JVM 状态和 MBean 的查看与操作界面。

## 当前状态

项目正在按新方案重写。先用模拟数据完成前端，界面定下来后再写后端。

- 前端：MBean 页面已完成；概览、内存、线程、接口记录、登录页面未开始
- 后端：未开始，`java-backend/` 是空的，所以根目录的 `mvn` 构建目前不能用
- `backup/java-backend/` 是旧方案的代码，只供参考，不要在上面修改或照搬其架构

## 目录

- `docs/功能设计.md`：功能范围、技术决定、页面、API、安全、实施顺序。开始新功能前先读
- `docs/MBean界面设计.md`：MBean 页面的显示、编辑和操作规则
- `frontend/`：Vue 3 + TypeScript + Vite
- `java-backend/`：组件本体，待重写。前端产物会打进它的 jar
- `demo/`：演示应用，像真实主项目一样通过 Maven 依赖引入组件。仍依赖旧组件的类，后端重写后要调整
- 根 `pom.xml`：只聚合构建 `java-backend` 和 `demo`，不是 parent

`docs/功能设计.md` 第 6 节中 MBean 值的格式是初稿，以 `frontend/src/api/types.ts` 为准。

## 命令

在 `frontend/` 执行，需要 Node.js 22.12 以上：

```bash
npm run dev      # 开发服务器，http://localhost:5173
npm run build    # 类型检查并构建
npm run e2e      # 浏览器测试，需要本机安装 Chrome；可指定名字：npm run e2e -- list json
```

## 前端约定

- 不使用 UI 组件库，样式集中在 `src/style.css`，路由是手写的 hash 路由
- `src/api/types.ts` 是前后端的数据契约，`src/api/mock.ts` 是模拟后端。新页面先在这两处加接口和模拟数据
- `long` 等可能丢失精度的数字用字符串传输
- 集合和对象统一用只读的 JSON 文本框显示，长内容限制高度并出现滚动条
- TypeScript 保持 5.9，升级前先确认 `vue-tsc` 支持
- 不要在 `<KeepAlive>` 内写模板注释，开发模式下会导致页面不渲染
- 新页面要在 `e2e/` 增加 `*.test.mjs`，`run.mjs` 会自动发现并并行运行

## 后端已确定的方案

- JDK 17 以上，Spring Boot 3.0 以上，包括 4.x。一个 jar 同时支持，只能用两边都有的类
- 控制台用 JDK 自带的 `com.sun.net.httpserver.HttpServer`，不用内嵌 Tomcat 和 Spring MVC
- JSON 用 Gson，打包时重定位包名。不使用主项目的 Jackson
- 用 `ManagementFactory.getPlatformMBeanServer()`，不注入 Spring 的 `MBeanServer`，它默认不存在
- MBean 返回的 bean 通过 getter 读取字段
- 没有配置密码时控制台不启动，只记日志
- 不自动开启 `spring.jmx.enabled`，只在 MBean 页面提示

## 约束

这个组件会装进别人的应用，不能影响主项目：

- 组件启动失败时只记日志，不能让主项目启动失败
- 不写磁盘，内存缓冲区都要有固定上限
- 前端产物不能放 jar 的 `static/`，会与主项目的首页冲突
- 配置项前缀为 `spring-jmx-console`

## 代码约定

- 注释和日志用中文
