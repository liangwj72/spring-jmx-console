package com.liangwj.spring.jmxConsole.mbean;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import javax.management.InstanceNotFoundException;
import javax.management.ListenerNotFoundException;
import javax.management.MBeanServer;
import javax.management.Notification;
import javax.management.NotificationListener;
import javax.management.ObjectName;

import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.json.OmitNull;

/** 订阅 MBean 的通知并缓存，由前端轮询。订阅数、条数和大小都有上限 */
public class NotificationService {

    static final int MAX_SUBSCRIPTIONS = 20;
    static final int MAX_RECORDS = 200;
    /** 每个订阅缓存的附加数据总大小 */
    static final int MAX_TOTAL_SIZE = 1024 * 1024;
    static final int MAX_DATA_SIZE = 256 * 1024;
    static final Duration EXPIRE = Duration.ofMinutes(5);

    /** 对应契约中的 NotificationRecord */
    public record NotificationRecord(long id, String sequence, long time, String type, String message, String source,
            @JsonAdapter(value = OmitNull.class, nullSafe = false) Value userData) {
    }

    private final MBeanServer server;
    private final MBeanService mbeans;
    private final Clock clock;
    private final AtomicLong ids = new AtomicLong();
    private final Map<String, Subscription> subscriptions = new LinkedHashMap<>();

    public NotificationService(MBeanServer server, MBeanService mbeans, Clock clock) {
        this.server = server;
        this.mbeans = mbeans;
        this.clock = clock;
    }

    /** 收到通知时，运行在主项目发出通知的线程中，所以不能抛出异常，也不能长时间等待 */
    private final class Subscription implements NotificationListener {

        private final ObjectName name;
        private final Deque<NotificationRecord> records = new ArrayDeque<>();
        private final Deque<Integer> sizes = new ArrayDeque<>();
        private int totalSize;
        private volatile long lastRead = clock.millis();

        Subscription(ObjectName name) {
            this.name = name;
        }

        boolean expired() {
            return clock.millis() - lastRead > EXPIRE.toMillis();
        }

        @Override
        public void handleNotification(Notification n, Object handback) {
            // 浏览器已经关闭，等下次有人订阅时再清理，这里只停止缓存
            if (expired()) {
                clear();
                return;
            }
            try {
                Object data = n.getUserData();
                ValueConverter.Sized sized = data == null ? null : ValueConverter.sized(data, MAX_DATA_SIZE);
                add(n, sized);
            } catch (Exception | LinkageError e) {
                // 不能影响主项目
            }
        }

        private synchronized void add(Notification n, ValueConverter.Sized data) {
            int size = data == null ? 0 : data.size();
            records.add(new NotificationRecord(ids.incrementAndGet(), String.valueOf(n.getSequenceNumber()), n.getTimeStamp(), n.getType(),
                    n.getMessage() == null ? "" : n.getMessage(), String.valueOf(n.getSource()), data == null ? null : data.value()));
            sizes.add(size);
            totalSize += size;
            while (records.size() > MAX_RECORDS || totalSize > MAX_TOTAL_SIZE) {
                records.remove();
                totalSize -= sizes.remove();
            }
        }

        private synchronized void clear() {
            records.clear();
            sizes.clear();
            totalSize = 0;
        }

        synchronized List<NotificationRecord> after(long id) {
            lastRead = clock.millis();
            return records.stream().filter(r -> r.id() > id).toList();
        }
    }

    public String subscribe(String name) {
        ObjectName objectName = mbeans.find(name);
        Subscription subscription = new Subscription(objectName);
        String id = UUID.randomUUID().toString();
        synchronized (subscriptions) {
            removeExpired();
            if (subscriptions.size() >= MAX_SUBSCRIPTIONS) {
                throw new ApiException(429, "TOO_MANY_SUBSCRIPTIONS", "最多同时订阅 " + MAX_SUBSCRIPTIONS + " 个，请先取消其他订阅");
            }
            try {
                server.addNotificationListener(objectName, subscription, null, null);
            } catch (InstanceNotFoundException e) {
                throw new ApiException(404, "MBEAN_NOT_FOUND", "MBean 不存在：" + name);
            } catch (RuntimeException e) {
                throw new ApiException(400, "NOT_SUPPORTED", "这个 MBean 不支持通知");
            }
            subscriptions.put(id, subscription);
        }
        return id;
    }

    /** 编号大于 after 的通知，按编号升序 */
    public List<NotificationRecord> poll(String id, long after) {
        Subscription subscription;
        synchronized (subscriptions) {
            removeExpired();
            subscription = subscriptions.get(id);
        }
        if (subscription == null) throw new ApiException(404, "SUBSCRIPTION_NOT_FOUND", "订阅不存在或已过期");
        if (!server.isRegistered(subscription.name)) {
            unsubscribe(id);
            throw new ApiException(404, "MBEAN_NOT_FOUND", "MBean 已被注销：" + subscription.name);
        }
        return subscription.after(after);
    }

    /** 不存在时忽略，可能已经过期 */
    public void unsubscribe(String id) {
        synchronized (subscriptions) {
            Subscription subscription = subscriptions.remove(id);
            if (subscription != null) removeListener(subscription);
        }
    }

    /** 控制台停止时取消全部订阅 */
    public void close() {
        synchronized (subscriptions) {
            subscriptions.values().forEach(this::removeListener);
            subscriptions.clear();
        }
    }

    private void removeExpired() {
        subscriptions.values().removeIf(s -> {
            if (!s.expired()) return false;
            removeListener(s);
            return true;
        });
    }

    private void removeListener(Subscription subscription) {
        try {
            server.removeNotificationListener(subscription.name, subscription);
        } catch (InstanceNotFoundException | ListenerNotFoundException | RuntimeException e) {
            // MBean 已被注销
        }
    }
}
