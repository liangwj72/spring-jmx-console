# Spring JMX Console Integration Tests

English | [简体中文](README_CN.md)

Tests that start real Spring Boot applications with the packaged component jar. The Spring Boot version can be switched. These modules are not published.

| Module | Type of host application |
|---|---|
| `java-backend-test` | Uses `spring-boot-starter-web`, started both as a Servlet application and as a non-web application |
| `java-backend-test-plain` | Only `spring-boot-starter`, with no Servlet on the classpath |

## Running

Requires JDK 17+ and Maven. Both modules depend on `java-backend`, so install it to the local Maven repository first, and again after changing the component. Run in the **repository root**:

```bash
mvn -f java-backend clean install
mvn -f java-backend-test clean package
mvn -f java-backend-test-plain clean package
```

- Spring Boot 3.5.16 is used by default. Switch with `-Dspring-boot.version=4.2.1`
- To run with every supported version, use `./test-all.sh`, which installs the component automatically
- Running `mvn clean package` in the root directory also runs both modules with the default version, without installing the component first
- Do not use `mvn test`: the tests run in the `package` phase so that they test the packaged jar
