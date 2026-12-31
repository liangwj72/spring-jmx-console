# Spring JMX Console

Web 版 jconsole。它是一个 Spring Boot **组件**（不能独立运行），由主项目引入后，在独立端口上提供 JVM 状态和 MBean 的查看与操作界面。

## 当前状态

项目正在按新方案重写。前端已用模拟数据完成，下一步是后端骨架，做法见 `docs/功能设计.md` 第 8 节。

- 前端：全部页面已完成（模拟数据），包括登录、概览、内存、线程、MBean、接口记录
- 前端尚未实现：图表导出 CSV、MBean 数值属性的曲线
- 后端：未开始，`java-backend/` 是空的，所以根目录的 `mvn` 构建目前不能用
- `backup/java-backend/` 是旧方案的代码，只供参考，不要在上面修改或照搬其架构

## 目录

- `docs/功能设计.md`：功能范围、技术决定、页面、API、安全、实施顺序。开始新功能前先读
- `docs/MBean界面设计.md`：MBean 页面的显示、编辑和操作规则
- `docs/JVM页面设计.md`：概览、内存、线程页面的显示和刷新规则
- `docs/接口记录页面设计.md`：接口记录页面的统计和过滤规则
- `frontend/`：Vue 3 + TypeScript + Vite
- `java-backend/`：组件本体，待重写。前端产物会打进它的 jar
- `demo/`：演示应用，像真实主项目一样通过 Maven 依赖引入组件。仍依赖旧组件的类，后端重写后要调整
- 根 `pom.xml`：只聚合构建 `java-backend` 和 `demo`，不是 parent

接口的数据格式以 `frontend/src/api/types.ts` 为准，后端按它实现。`docs/前端功能讨论稿.md` 是历史记录，不作为依据。

## 命令

在 `frontend/` 执行，需要 Node.js 22.12 以上：

```bash
npm run dev      # 开发服务器，http://localhost:5173
npm run build    # 类型检查并构建
npm run e2e      # 浏览器测试，需要本机安装 Chrome；可指定名字：npm run e2e -- list json
```

## 前端约定

- 不使用 UI 组件库，样式集中在 `src/style.css`，路由是手写的 hash 路由
- `src/api/types.ts` 是前后端的数据契约，`src/api/mock.ts` 是模拟后端，JVM 状态在 `src/api/mock-jvm.ts`，接口记录在 `src/api/mock-requests.ts`，登录在 `src/api/mock-login.ts`。新功能先在契约和模拟后端中加接口和数据
- MBean 的数字值用字符串传输，避免丢失精度
- 登录过期由 `src/api/index.ts` 统一处理：弹出登录框，登录后重发请求，页面不需要单独处理
- 自动刷新统一用 `src/polling.ts`，图表统一用 `LineChart.vue`，不使用图表库
- 集合和对象统一用只读的 JSON 文本框显示，长内容限制高度并出现滚动条
- TypeScript 保持 5.9，升级前先确认 `vue-tsc` 支持
- 不要在 `<KeepAlive>` 内写模板注释，开发模式下会导致页面不渲染
- 新页面要在 `e2e/` 增加 `*.test.mjs`，`run.mjs` 会自动发现并并行运行。`common.mjs` 的 `launch()` 默认已登录，需要等待时间流逝时用 `page.clock` 快进

## 后端已确定的方案

- JDK 17 以上，Spring Boot 3.0 以上，包括 4.x。一个 jar 同时支持，只能用两边都有的类
- 控制台用 JDK 自带的 `com.sun.net.httpserver.HttpServer`，不用内嵌 Tomcat 和 Spring MVC
- JSON 用 Gson，打包时重定位包名。不使用主项目的 Jackson
- 用 `ManagementFactory.getPlatformMBeanServer()`，不注入 Spring 的 `MBeanServer`，它默认不存在
- MBean 返回的 bean 通过 getter 读取字段
- 没有配置密码时控制台不启动，只记日志
- 默认监听所有 IP，可用 `address` 限制。k8s 中不通过 Service 或 ingress 暴露，否则不知道看的是哪个 Pod
- Maven 构建时自动调用 npm 构建前端，可用参数跳过；另建测试模块，用参数切换 Boot 版本
- 一次返回的内容最多 5 MB，超出后停止展开并写明原因
- 不自动开启 `spring.jmx.enabled`，只在 MBean 页面提示需要设置 `spring.jmx.enabled=true`
- 接口记录默认开启，只记录请求时间、请求方法、地址、查询参数、状态码、耗时，不记录请求体和响应体
- 登录 30 分钟无操作或满 12 小时失效，自动刷新算有操作；连续失败 5 次后等待 30 秒

## 约束

这个组件会装进别人的应用，不能影响主项目：

- 组件启动失败时只记日志，不能让主项目启动失败
- 不写磁盘，内存缓冲区都要有固定上限
- 前端产物不能放 jar 的 `static/`，会与主项目的首页冲突
- 配置项前缀为 `spring-jmx-console`

## 协作方式

- 新页面和较大的改动先讨论方案，确认后再写代码，并把结论写入 `docs/`

## 代码约定

- 注释和日志用中文
