package com.liangwj.spring.jmxConsole.http;

/** 不是 JSON 的返回内容 */
public record Content(String type, byte[] body) {
}
