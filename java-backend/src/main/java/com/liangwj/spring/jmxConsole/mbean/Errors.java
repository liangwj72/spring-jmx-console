package com.liangwj.spring.jmxConsole.mbean;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.UndeclaredThrowableException;

import javax.management.MBeanException;
import javax.management.ReflectionException;
import javax.management.RuntimeErrorException;
import javax.management.RuntimeMBeanException;
import javax.management.RuntimeOperationsException;

final class Errors {

    private static final int MAX_LENGTH = 2000;

    private Errors() {
    }

    /** 去掉 JMX 和反射的包装，返回业务代码真正抛出的异常 */
    static String describe(Throwable e) {
        while (e.getCause() != null && isWrapper(e)) e = e.getCause();
        String text;
        try {
            text = e.toString();
        } catch (RuntimeException broken) {
            text = e.getClass().getName();
        }
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) + "…" : text;
    }

    private static boolean isWrapper(Throwable e) {
        return e instanceof MBeanException || e instanceof RuntimeMBeanException || e instanceof RuntimeErrorException
                || e instanceof ReflectionException || e instanceof RuntimeOperationsException
                || e instanceof InvocationTargetException || e instanceof UndeclaredThrowableException;
    }
}
