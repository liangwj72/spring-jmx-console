# Spring JMX Console Backend Component

English | [简体中文](README_CN.md)

The jar that is delivered. A host application includes it as a Maven dependency, and it cannot run on its own. For how to add and configure it, see the [root README](../README.md#using-it-in-your-project). To see it in action, run the [demo](../demo/README.md).

## Building

Requires JDK 17+, Maven, and Node.js 22.12+. No other module has to be built first: the build runs `npm ci` and `npm run build` automatically and puts the `frontend` output into the jar.

Run in the **repository root**:

```bash
mvn -f java-backend clean install                       # Build, run unit tests, and install to the local Maven repository
mvn -f java-backend clean install -Dskip.frontend=true  # Skip the frontend; Node.js is not needed, and the jar contains no web pages
```

Use `install` because the other modules, and other projects on your machine, read the component from the local repository. A jar built without the frontend also overwrites the copy there, so run a full build again when you need the web pages.

## Code overview

| Package | Contents |
|---|---|
| Root package | Auto-configuration, starting and stopping the console |
| `config` | Configuration properties |
| `http` | HTTP server, routing, login and read-only checks |
| `api` | The API endpoints |
| `security` | Login sessions and login rate limiting |
| `jvm` | Overview, memory, threads, and scheduled sampling |
| `mbean` | Reading and writing MBeans, value conversion, notifications, redaction |
| `request` | Request log |
| `json` | JSON reading and writing. Gson is relocated to a different package at build time so that it does not conflict with the host application |

For the design, see the [functional design](../docs/功能设计.md) (in Chinese). Tests that depend on the Spring Boot version are in [java-backend-test](../java-backend-test/README.md).
