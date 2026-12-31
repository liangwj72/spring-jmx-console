package com.liangwj.spring.jmxConsole.http;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/** JDK 自带的 HttpServer，使用少量守护线程 */
public class ConsoleServer {

    private static final int THREADS = 8;
    private static final int QUEUE = 50;

    private final HttpServer server;
    private final ThreadFactory threads = daemonThreads();
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            THREADS, THREADS, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(QUEUE), threads);
    private boolean started;

    private ConsoleServer(HttpServer server) {
        this.server = server;
        // 空闲时不占用线程
        executor.allowCoreThreadTimeOut(true);
    }

    /** 占用端口，但还不处理请求 */
    public static ConsoleServer bind(String address, int port) throws IOException {
        return new ConsoleServer(HttpServer.create(new InetSocketAddress(InetAddress.getByName(address), port), 0));
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void start(HttpHandler handler) throws InterruptedException {
        server.createContext("/", handler);
        server.setExecutor(executor);
        // 派发线程会继承创建者的守护属性。主线程不是守护线程，直接启动会让非 Web 的主项目无法退出
        Thread starter = threads.newThread(server::start);
        starter.start();
        starter.join();
        started = true;
    }

    public void stop() {
        // 没有启动过时，stop 只关闭端口
        server.stop(0);
        if (started) executor.shutdownNow();
    }

    private static ThreadFactory daemonThreads() {
        AtomicInteger number = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, "jmx-console-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
