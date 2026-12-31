# Spring JMX Console Frontend

English | [简体中文](README_CN.md)

The web interface of JMX Console, built with Vue 3, TypeScript, and Vite.

All pages are complete. Development uses mock data by default, so no backend is needed, and both the username and password are `admin`. For the interface design, see the following documents (in Chinese): [overview, memory, and threads pages](../docs/JVM页面设计.md), [MBean page](../docs/MBean界面设计.md), and [request log page](../docs/接口记录页面设计.md).

## Building and development

Requires Node.js 22.12+. No other module has to be built first. Building `java-backend` also builds the frontend, so you normally do not need to run `npm run build` yourself.

Run in `frontend/`:

```bash
npm install
npm run dev       # Use mock data, then open http://localhost:5173
npm run dev:demo  # Connect to a running demo, http://127.0.0.1:60080 by default; change it with the JMX_CONSOLE_URL environment variable
npm run build     # Type-check and build to dist/, without mock data
npm run e2e       # Browser tests; starts a development server with mock data automatically
npm run e2e:demo  # Run the MBean, JVM state, and request log tests against the real demo; run mvn clean package in the root directory first
```

`dev:demo` needs a running demo. See the [demo README](../demo/README.md) for how to start it. The username is `admin` and the password is `demo-password`. `e2e:demo` starts the demo itself, so you only need to build it first.

The browser tests are in `e2e/` and require Chrome to be installed. To run only some of them: `npm run e2e -- list json`. Screenshots are saved in `e2e/screenshots/`.

## Code overview

- `src/api/types.ts`: the data format shared by frontend and backend, which the backend implements
- `src/api/http.ts`: the real API
- `src/api/mock.ts`: the mock backend; invoking operations really changes the attributes
- `src/api/mock-jvm.ts`: mock JVM state, including 24 hours of samples, one deadlock, and threads that terminate
- `src/api/mock-requests.ts`: mock request log, which grows over time
- `src/api/mock-login.ts`: mock login sessions
- `src/api/index.ts`: handles login expiry and chooses between mock data and the real API
- `src/polling.ts`: auto-refresh, plus the time range and refresh interval shared by the pages
- `src/components/`: interface components; no UI component library is used

The "模拟数据" (mock data) menu in the upper-right corner (`MockMenu.vue`) only appears when mock data is in use.

## Relationship with the backend

The build output is packaged into the `java-backend` jar and served on the console port (60080 by default), so users do not deploy it separately. It must not be placed in the jar's `static/` directory: the host application also serves that directory, and the two `index.html` files would conflict.
