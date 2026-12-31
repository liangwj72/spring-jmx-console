package com.liangwj.spring.jmxConsole.http;

/** 接口的访问要求 */
public enum Access {
    /** 不需要登录 */
    PUBLIC,
    /** 需要登录，只读模式下也可以使用 */
    READ,
    /** 需要登录，会改变主项目的状态，只读模式下禁止 */
    WRITE
}
