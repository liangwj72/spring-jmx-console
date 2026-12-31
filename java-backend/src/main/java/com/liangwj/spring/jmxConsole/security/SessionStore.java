package com.liangwj.spring.jmxConsole.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/** 登录会话，只保存在内存中 */
public class SessionStore {

    static final Duration IDLE = Duration.ofMinutes(30);
    static final Duration LONGEST = Duration.ofHours(12);
    static final int MAX_SESSIONS = 100;

    private record Session(String user, long loginAt, long lastAccess) {
    }

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new HashMap<>();

    public SessionStore(Clock clock) {
        this.clock = clock;
    }

    /** 返回新会话的令牌。会话已满时，去掉最久没有使用的 */
    public synchronized String create(String user) {
        long now = clock.millis();
        sessions.values().removeIf(s -> expired(s, now));
        if (sessions.size() >= MAX_SESSIONS) {
            sessions.entrySet().stream()
                    .min(Comparator.comparingLong(e -> e.getValue().lastAccess()))
                    .map(Map.Entry::getKey)
                    .ifPresent(sessions::remove);
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(user, now, now));
        return token;
    }

    /** 返回会话的用户并更新使用时间。令牌无效或已过期时返回 null */
    public synchronized String touch(String token) {
        Session session = sessions.get(token);
        if (session == null) return null;
        long now = clock.millis();
        if (expired(session, now)) {
            sessions.remove(token);
            return null;
        }
        sessions.put(token, new Session(session.user(), session.loginAt(), now));
        return session.user();
    }

    public synchronized void remove(String token) {
        sessions.remove(token);
    }

    private static boolean expired(Session s, long now) {
        return now - s.lastAccess() > IDLE.toMillis() || now - s.loginAt() > LONGEST.toMillis();
    }
}
