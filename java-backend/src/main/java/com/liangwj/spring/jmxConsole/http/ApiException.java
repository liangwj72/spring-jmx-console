package com.liangwj.spring.jmxConsole.http;

/** 返回给前端的错误，对应契约中的 ApiError */
public class ApiException extends RuntimeException {

    private final int status;
    private final String code;
    private final Long retryAfter;

    public ApiException(int status, String code, String message) {
        this(status, code, message, null);
    }

    /** @param retryAfter 还要等待的秒数，只用于 TOO_MANY_ATTEMPTS */
    public ApiException(int status, String code, String message, Long retryAfter) {
        // 用于正常的流程控制，不需要堆栈
        super(message, null, false, false);
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Long retryAfter() {
        return retryAfter;
    }
}
