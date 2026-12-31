package com.liangwj.spring.jmxConsole.mbean;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RedactorTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "-Ddb.password=a b c            | -Ddb.password=******",
            "java -Dx.token=abc -Xmx1g      | java -Dx.token=****** -Xmx1g",
            "app.jar --db.password=x --a=b  | app.jar --db.password=****** --a=b",
            "app.jar --password x1 run      | app.jar --password ****** run",
            "jdbc:h2:mem?user=sa&password=p&ssl=true | jdbc:h2:mem?user=sa&password=******&ssl=true",
            "-Durl=redis://user:pw@host/0   | -Durl=redis://user:******@host/0",
            "-Xmx512m                       | -Xmx512m",
            "java.version=17                | java.version=17",
    })
    void 文本中的敏感内容(String text, String expected) {
        assertEquals(expected, Redactor.scan(text));
    }

    @Test
    void 逐行处理() {
        assertEquals("a=1\nmy.secret=******\nb=2\n", Redactor.scan("a=1\nmy.secret=x y\nb=2\n"));
    }
}
