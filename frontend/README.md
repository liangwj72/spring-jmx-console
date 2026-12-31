# Spring JMX Console 前端

JMX Console 的 Web 界面，使用 Vue 3、TypeScript 和 Vite。

已完成全部页面，使用模拟数据，不需要启动后端。登录的账号和密码都是 `admin`。界面设计见[概览、内存、线程页面设计](../docs/JVM页面设计.md)、[MBean 界面设计](../docs/MBean界面设计.md)和[接口记录页面设计](../docs/接口记录页面设计.md)。

## 开发

需要 Node.js 22.12 以上：

```bash
npm install
npm run dev     # 启动后访问 http://localhost:5173
npm run build   # 类型检查并构建到 dist/
npm run e2e     # 浏览器测试，会自动启动临时的开发服务器
```

浏览器测试在 `e2e/`，需要本机安装 Chrome。只运行其中几个：`npm run e2e -- list json`。截图保存在 `e2e/screenshots/`。

## 代码说明

- `src/api/types.ts`：前后端之间的数据格式，后端按它实现
- `src/api/mock.ts`：模拟后端，执行操作会真正改变属性
- `src/api/mock-jvm.ts`：模拟的 JVM 状态，包含 24 小时的采样、一组死锁和会结束的线程
- `src/api/mock-requests.ts`：模拟的接口记录，会陆续增加
- `src/api/mock-login.ts`：模拟的登录会话
- `src/api/index.ts`：处理登录过期；选择使用模拟数据还是真实接口
- `src/polling.ts`：自动刷新，以及各页共用的时间范围和刷新间隔
- `src/components/`：界面组件，没有使用 UI 组件库

页面右上角的“模拟数据”选项仅用于演示，接入后端后删除。

## 与后端的关系

构建产物最终会打进 `java-backend` 的 jar，由控制台端口（默认 60080）提供访问，使用者不需要单独部署。产物不能放在 jar 的 `static/` 目录：主项目也会读取该目录，两边的 `index.html` 会冲突。
