package com.liangwj.spring.jmxConsole.http;

public interface Authenticator {

    /** 返回当前用户，没有登录或已过期时返回 null */
    String authenticate(Request request);
}
