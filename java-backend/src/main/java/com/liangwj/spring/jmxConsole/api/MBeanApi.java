package com.liangwj.spring.jmxConsole.api;

import java.util.List;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import com.google.gson.JsonElement;
import com.liangwj.spring.jmxConsole.http.Access;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.http.Request;
import com.liangwj.spring.jmxConsole.http.Router;
import com.liangwj.spring.jmxConsole.mbean.MBeanService;
import com.liangwj.spring.jmxConsole.mbean.NotificationService;

/** MBean 的查看、修改、操作和通知 */
public class MBeanApi {

    private static final Log log = LogFactory.getLog(MBeanApi.class);

    record AttributeForm(String name, String attr, JsonElement value) {
    }

    record InvokeForm(String name, String operation, List<String> signature, List<JsonElement> args) {
    }

    record SubscribeForm(String name) {
    }

    private final MBeanService mbeans;
    private final NotificationService notifications;

    public MBeanApi(MBeanService mbeans, NotificationService notifications) {
        this.mbeans = mbeans;
        this.notifications = notifications;
    }

    public void register(Router router) {
        router.add("GET", "/api/mbeans", Access.READ, r -> mbeans.list());
        router.add("GET", "/api/mbeans/detail", Access.READ, r -> mbeans.detail(r.param("name")));
        router.add("GET", "/api/mbeans/attributes", Access.READ, r -> mbeans.readAttributes(r.param("name")));
        router.add("GET", "/api/mbeans/value", Access.READ, r -> mbeans.readValue(r.param("name"), r.param("attr")));
        router.add("PUT", "/api/mbeans/attributes", Access.WRITE, this::setAttribute);
        router.add("POST", "/api/mbeans/invoke", Access.WRITE, this::invoke);
        // 订阅不改变主项目的状态，只读模式下也可以使用
        router.add("POST", "/api/notifications/subscriptions", Access.READ, r -> notifications.subscribe(required(r.body(SubscribeForm.class).name(), "name")));
        router.add("GET", "/api/notifications/subscriptions/{id}", Access.READ, r -> notifications.poll(r.pathVariable("id"), after(r)));
        router.add("DELETE", "/api/notifications/subscriptions/{id}", Access.READ, r -> {
            notifications.unsubscribe(r.pathVariable("id"));
            return null;
        });
    }

    private Object setAttribute(Request request) throws Exception {
        AttributeForm form = request.body(AttributeForm.class);
        String name = required(form.name(), "name");
        String attribute = required(form.attr(), "attr");
        // 提交 null 时是 JsonNull，缺少这个字段时才是 Java 的 null
        JsonElement value = required(form.value(), "value");
        // 不记录值，其中可能有敏感内容
        log.info("JMX 控制台修改属性，用户 " + request.user() + "：" + name + " 的 " + attribute);
        mbeans.setAttribute(name, attribute, value);
        return null;
    }

    private Object invoke(Request request) throws Exception {
        InvokeForm form = request.body(InvokeForm.class);
        String name = required(form.name(), "name");
        String operation = required(form.operation(), "operation");
        List<String> signature = required(form.signature(), "signature");
        List<JsonElement> args = required(form.args(), "args");
        log.info("JMX 控制台调用操作，用户 " + request.user() + "：" + name + " 的 " + operation + "(" + String.join(", ", signature) + ")");
        return mbeans.invoke(name, operation, signature, args);
    }

    private static <T> T required(T value, String field) {
        if (value == null) throw new ApiException(400, "BAD_REQUEST", "缺少参数：" + field);
        return value;
    }

    private static long after(Request request) {
        try {
            return Long.parseLong(request.param("after"));
        } catch (NumberFormatException e) {
            throw new ApiException(400, "BAD_REQUEST", "after 应该是整数");
        }
    }
}
