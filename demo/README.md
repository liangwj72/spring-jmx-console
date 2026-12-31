# Spring JMX Console Demo

English | [简体中文](README_CN.md)

An ordinary Spring Boot web application that includes `java-backend` as a Maven dependency. It serves two purposes:

- An integration example
- A real host application for verifying the component during development

## Building

Requires JDK 17+, Maven, and Node.js 22.12+. The demo depends on the `java-backend` jar. Run either of the following in the **repository root**:

```bash
# Build the component and the demo together; no other module has to be built first
mvn clean package -pl demo -am

# Build only the demo; the component must be installed to the local Maven repository first
mvn -f java-backend clean install
mvn -f demo clean package
```

If Maven cannot find `com.liangwj:spring-jmx-console`, the component has not been installed. Install it again after changing it, otherwise the old jar is used.

## Running

Run the jar after building:

```bash
java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

You can also start it from source without packaging. The component must be installed first here too:

```bash
mvn -f demo spring-boot:run
```

Running `demo.Application` in an IDE works as well.

The application keeps running until you press `Ctrl+C`.

| URL | Description |
|---|---|
| http://localhost:8080 | Demo home page |
| http://localhost:8080/api/demo | Demo endpoint |
| http://localhost:8080/api/slow?ms=3000 | Slow endpoint, for trying out the request log |
| http://localhost:8080/api/async?ms=1000 | Endpoint that responds asynchronously |
| http://localhost:8080/api/error | Endpoint that always fails |
| http://localhost:8080/swagger-ui/index.html | API documentation of the demo |
| http://localhost:60080 | JMX console, accessible from this machine only (username `admin`, password `demo-password`) |

If a port is in use, change it with environment variables:

```bash
HTTP_PORT=18080 JMX_CONSOLE_PORT=16080 java -jar demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar
```

Use the `JMX_CONSOLE_PASSWORD` environment variable to change the password.

## Code overview

- `demo.Application`: main class
- `demo.api`: demo endpoints
- `demo.mbean`: demo MBeans, one for each of three styles: `UserService` uses Spring annotations, `Settings` implements an `MXBean` interface, and `CacheManager` implements `DynamicMBean`. There is also `ThreadDemo`, whose operations can be invoked in the console to create deadlocks and CPU load
- `application-no-jmx-console.yml`: an example with the console disabled. Start with `--spring.profiles.active=no-jmx-console` to use it

The names and initial data in `demo.mbean` match the frontend's mock backend, and the frontend browser tests use them to check the real backend (`npm run e2e:demo`). When you change them, change `frontend/src/api/mock.ts` as well.

## To do

- Make `/api/demo` accept a `message` parameter and return `输入内容是: ` ("The input is: ") followed by `message`
