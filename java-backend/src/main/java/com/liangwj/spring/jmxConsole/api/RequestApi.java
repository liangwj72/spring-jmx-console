package com.liangwj.spring.jmxConsole.api;

import com.liangwj.spring.jmxConsole.http.Access;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.http.Request;
import com.liangwj.spring.jmxConsole.http.Router;
import com.liangwj.spring.jmxConsole.request.RequestBuffer;

/** 接口记录 */
public class RequestApi {

    private final RequestBuffer buffer;
    private final String unavailable;

    /** unavailable 是不可用的原因，可用时为 null */
    public RequestApi(RequestBuffer buffer, String unavailable) {
        this.buffer = buffer;
        this.unavailable = unavailable;
    }

    public void register(Router router) {
        router.add("GET", "/api/requests", Access.READ, this::read);
        router.add("DELETE", "/api/requests", Access.WRITE, this::clear);
    }

    private Object read(Request request) {
        checkAvailable();
        try {
            return buffer.read(Long.parseLong(request.param("after")));
        } catch (NumberFormatException e) {
            throw new ApiException(400, "BAD_REQUEST", "after 应该是整数");
        }
    }

    private Object clear(Request request) {
        checkAvailable();
        buffer.clear();
        return null;
    }

    private void checkAvailable() {
        if (unavailable != null) throw new ApiException(404, "REQUEST_LOG_UNAVAILABLE", "接口记录不可用：" + unavailable);
    }
}
