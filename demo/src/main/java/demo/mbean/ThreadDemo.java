package demo.mbean;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.jmx.export.annotation.ManagedOperation;
import org.springframework.jmx.export.annotation.ManagedOperationParameter;
import org.springframework.jmx.export.annotation.ManagedResource;
import org.springframework.stereotype.Component;

/** 制造各种线程状态，用来查看控制台的线程页面 */
@Component
@ManagedResource(objectName = "demo:type=ThreadDemo", description = "制造死锁和 CPU 占用，用来查看线程页面")
public class ThreadDemo {

	private final AtomicInteger number = new AtomicInteger();

	static class OrderLock {
	}

	static class StockLock {
	}

	@ManagedOperation(description = "用 synchronized 制造一组死锁，重启后才能恢复")
	public void monitorDeadlock() {
		int n = number.incrementAndGet();
		Object order = new OrderLock();
		Object stock = new StockLock();
		CountDownLatch bothHeld = new CountDownLatch(2);
		start("order-worker-" + n, () -> lockBoth(order, stock, bothHeld));
		start("stock-worker-" + n, () -> lockBoth(stock, order, bothHeld));
	}

	private static void lockBoth(Object first, Object second, CountDownLatch bothHeld) {
		synchronized (first) {
			waitForOther(bothHeld);
			synchronized (second) {
				throw new IllegalStateException("不会执行到这里");
			}
		}
	}

	@ManagedOperation(description = "用 ReentrantLock 制造一组死锁，重启后才能恢复")
	public void lockDeadlock() {
		int n = number.incrementAndGet();
		ReentrantLock a = new ReentrantLock();
		ReentrantLock b = new ReentrantLock();
		CountDownLatch bothHeld = new CountDownLatch(2);
		start("lock-a-worker-" + n, () -> lockBoth(a, b, bothHeld));
		start("lock-b-worker-" + n, () -> lockBoth(b, a, bothHeld));
	}

	private static void lockBoth(ReentrantLock first, ReentrantLock second, CountDownLatch bothHeld) {
		first.lock();
		waitForOther(bothHeld);
		second.lock();
	}

	/** 等两个线程都拿到第一把锁，保证每次都会死锁 */
	private static void waitForOther(CountDownLatch bothHeld) {
		bothHeld.countDown();
		try {
			bothHeld.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@ManagedOperation(description = "启动一个占满一个核心的线程")
	@ManagedOperationParameter(name = "seconds", description = "持续的秒数，最多 60")
	public void burnCpu(int seconds) {
		long end = System.nanoTime() + Math.min(seconds, 60) * 1_000_000_000L;
		start("cpu-burner-" + number.incrementAndGet(), () -> {
			while (System.nanoTime() < end) {
				Thread.onSpinWait();
			}
		});
	}

	private static void start(String name, Runnable task) {
		Thread thread = new Thread(task, name);
		// 不妨碍应用正常退出
		thread.setDaemon(true);
		thread.start();
	}
}
