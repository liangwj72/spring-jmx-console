# Spring JMX Console 前端

JMX Console 的 Web 界面，使用 Vue 3、TypeScript 和 Vite。

目前只有 MBean 页面，使用模拟数据，不需要启动后端。界面设计见 [MBean 界面设计](../docs/MBean界面设计.md)。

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
- `src/api/index.ts`：选择使用模拟数据还是真实接口
- `src/components/`：界面组件，没有使用 UI 组件库

页面右上角的“模拟数据”选项仅用于演示，接入后端后删除。

## 与后端的关系

构建产物最终会打进 `java-backend` 的 jar，由控制台端口（默认 60080）提供访问，使用者不需要单独部署。产物不能放在 jar 的 `static/` 目录：主项目也会读取该目录，两边的 `index.html` 会冲突。
