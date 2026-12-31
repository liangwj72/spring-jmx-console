# Spring JMX Console

English | [简体中文](README_CN.md)

A web version of jconsole: add one dependency to a Spring Boot project, then view and operate its MBeans in a browser. It listens on its own port and does not use the host application's port.

## Background

jconsole is a very handy tool. It shows the state of a JVM, lets you inspect and invoke MBeans, and finds deadlocks. In deployed environments, however, it is rarely usable. Most projects now run in Kubernetes, and connecting jconsole to a container takes complicated configuration, brings security risks, and is close to impossible in practice.

Since most Java projects are built on Spring, this project turns the features of jconsole into a self-contained Spring component with a web interface, which makes them much easier to use.

The component is designed to:

- Work with any Java project that uses Spring Boot
- Support most Spring Boot versions and be simple to use: add the dependency and edit the configuration file
- Listen on a separate port, without affecting the host application
- Be stateless and never write files to disk, again to avoid affecting the host application
- Provide basic security, with the login username and password set in the configuration file

## Project structure

| Directory | Description |
|---|---|
| [java-backend](java-backend/README.md) | The backend component, the jar that is delivered |
| [java-backend-test](java-backend-test/README.md) | Tests the component against each supported Spring Boot version |
| [java-backend-test-plain](java-backend-test/README.md) | Tests a host application without Servlet |
| [frontend](frontend/README.md) | The Vue frontend, whose build output is packaged into the backend jar |
| [demo](demo/README.md) | A demo project that uses the component the way a real host application does |

Dependencies: `frontend` build output → `java-backend` jar → `demo` and the two test modules

If you develop this project with Claude Code, see the [skill guide](docs/skill使用说明.md) (in Chinese) for the available skills.

## Quick start

Requires JDK 17+, Maven, and Node.js 22.12+. Run in the root directory:

```bash
mvn clean package
java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

Then open:

- Demo project: http://localhost:8080
- Console: http://localhost:60080 (username `admin`, password `demo-password`)

## Building

Running `mvn clean package` in the root directory builds all modules in dependency order and runs the tests. The frontend is built automatically, and no module has to be built beforehand.

To build a single module, run one of these in the root directory:

| Module | Command | Build first |
|---|---|---|
| frontend | `cd frontend && npm install && npm run build` | None |
| java-backend | `mvn -f java-backend clean install` | None, `frontend` is built automatically |
| java-backend-test | `mvn -f java-backend-test clean package` | `java-backend` |
| java-backend-test-plain | `mvn -f java-backend-test-plain clean package` | `java-backend` |
| demo | `mvn -f demo clean package` | `java-backend` |

- When you build one of the last three modules on its own, Maven reads the component from the local repository, so run `install` for `java-backend` first. Run it again after changing the component, otherwise the old jar is used
- If you only change the backend, add `-Dskip.frontend=true` to skip the frontend. The resulting jar contains no web pages
- `./test-all.sh` runs the tests with every supported Spring Boot version and installs the component automatically

The root `pom.xml` only builds the modules together. It is not their parent.

## Using it in your project

Supports JDK 17+ and Spring Boot 3.0+ (including 4.x). The component has not been published to Maven Central yet, so install it to your local repository first:

```bash
mvn -f java-backend clean install
```

Add the dependency to the host application:

```xml
<dependency>
    <groupId>com.liangwj</groupId>
    <artifactId>spring-jmx-console</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

Then configure it in `application.yml`:

```yaml
spring:
    jmx:
        enabled: true   # Required, otherwise your project's own MBeans are not visible

spring-jmx-console:
    port: 60080
    username: admin
    password: ${JMX_CONSOLE_PASSWORD}   # Required, otherwise the console does not start
    request-log:                        # Request log; everything below is optional
        enabled: true
        max-size: 1000
        exclude: [/actuator/**]         # Paths not to record, without the context path
```

- `spring.jmx.enabled` defaults to `false` in Spring Boot. Without it the console still shows JVM data, but MBeans annotated with `@ManagedResource` are not registered and cannot be viewed
- If operation parameters are shown as `p1`, compile the host application with `-parameters`. `spring-boot-starter-parent` already does this by default
- If no password is set, or the referenced environment variable does not exist, the console only logs the reason. The host application is not affected
- The console listens on all IP addresses by default. Use `address` to restrict it. In Kubernetes, do not expose it through a Service or ingress. Use `kubectl port-forward` to connect to a specific Pod
- The request log only supports Servlet web applications. In other projects its menu entry is hidden

For all configuration options and security notes, see section 7 of the [functional design](docs/功能设计.md) (in Chinese).
