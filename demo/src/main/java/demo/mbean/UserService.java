package demo.mbean;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.management.Notification;

import org.springframework.jmx.export.annotation.ManagedAttribute;
import org.springframework.jmx.export.annotation.ManagedNotification;
import org.springframework.jmx.export.annotation.ManagedOperation;
import org.springframework.jmx.export.annotation.ManagedOperationParameter;
import org.springframework.jmx.export.annotation.ManagedResource;
import org.springframework.jmx.export.notification.NotificationPublisher;
import org.springframework.jmx.export.notification.NotificationPublisherAware;
import org.springframework.stereotype.Component;

/**
 * 用 Spring 注解暴露的 MBean，包含各种类型的属性和操作。
 * 名称和初始数据与前端的模拟后端（frontend/src/api/mock.ts）相同，两边运行同样的浏览器测试，修改时要一起改。
 */
@Component
@ManagedResource(objectName = UserService.NAME, description = "用户服务，包含各种类型的属性")
@ManagedNotification(name = "javax.management.Notification", notificationTypes = "demo.user.added", description = "用 addUser(String, int) 添加用户后发出")
public class UserService implements NotificationPublisherAware {

	static final String NAME = "demo:type=UserService";

	private final AtomicLong sequence = new AtomicLong();
	private final User lisi = new User("李四", 9);
	private final User wangwu = new User("王五", 7);
	private final Team team = new Team("研发", IntStream.range(0, 80).mapToObj(i -> new User("成员" + (i + 1), 20 + i % 30)).toList());
	private NotificationPublisher publisher;

	/** 修改时换成新的列表，读取时不需要加锁 */
	private volatile List<User> users;
	private volatile int maxAge = 60;
	private volatile String title = "用户服务";
	private volatile boolean enabled = true;
	private volatile Level level = Level.LOW;
	private volatile Date resetAt = new Date();
	private volatile int[] ports = { 8080, 8081 };
	private volatile String[] tags = { "内部", "测试" };
	private volatile List<Long> ids = List.of(1L, 2L);

	public UserService() {
		lisi.setFriend(wangwu);
		wangwu.setFriend(lisi);
		users = List.of(lisi, wangwu);
	}

	@Override
	public void setNotificationPublisher(NotificationPublisher publisher) {
		this.publisher = publisher;
	}

	// ---------- 可以编辑的属性 ----------

	@ManagedAttribute(description = "最大年龄")
	public int getMaxAge() {
		return maxAge;
	}

	@ManagedAttribute
	public void setMaxAge(int maxAge) {
		this.maxAge = maxAge;
	}

	@ManagedAttribute(description = "标题")
	public String getTitle() {
		return title;
	}

	@ManagedAttribute
	public void setTitle(String title) {
		this.title = title;
	}

	@ManagedAttribute(description = "是否启用")
	public boolean isEnabled() {
		return enabled;
	}

	@ManagedAttribute
	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	@ManagedAttribute(description = "级别")
	public Level getLevel() {
		return level;
	}

	@ManagedAttribute
	public void setLevel(Level level) {
		this.level = level;
	}

	@ManagedAttribute(description = "上次重置时间")
	public Date getResetAt() {
		return resetAt;
	}

	@ManagedAttribute
	public void setResetAt(Date resetAt) {
		this.resetAt = resetAt;
	}

	@ManagedAttribute(description = "端口，数组")
	public int[] getPorts() {
		return ports;
	}

	@ManagedAttribute
	public void setPorts(int[] ports) {
		this.ports = ports;
	}

	@ManagedAttribute(description = "标签，数组")
	public String[] getTags() {
		return tags;
	}

	@ManagedAttribute
	public void setTags(String[] tags) {
		this.tags = tags;
	}

	// ---------- 可写，但页面上不能编辑的属性 ----------

	@ManagedAttribute(description = "Spring 暴露的 List<Long>，元素类型未知")
	public List<Long> getIds() {
		return ids;
	}

	@ManagedAttribute
	public void setIds(List<Long> ids) {
		this.ids = ids;
	}

	@ManagedAttribute(description = "管理员")
	public User getAdmin() {
		return users.isEmpty() ? null : users.get(0);
	}

	@ManagedAttribute
	public void setAdmin(User admin) {
		// 只用来演示类型是对象的可写属性
	}

	@ManagedAttribute(description = "成绩")
	public Map<String, Integer> getScores() {
		Map<String, Integer> scores = new LinkedHashMap<>();
		scores.put("语文", 90);
		scores.put("数学", 100);
		return scores;
	}

	@ManagedAttribute
	public void setScores(Map<String, Integer> scores) {
		// 只用来演示类型是 Map 的可写属性
	}

	@ManagedAttribute(description = "只写属性")
	public void setPassword(String password) {
		// 只用来演示只写属性
	}

	// ---------- 只读属性 ----------

	@ManagedAttribute(description = "用户数量")
	public int getUserCount() {
		return users.size();
	}

	@ManagedAttribute(description = "所有用户")
	public List<User> getUsers() {
		return users;
	}

	@ManagedAttribute(description = "值是 bean 的 Map")
	public Map<String, User> getUsersByCity() {
		Map<String, User> result = new LinkedHashMap<>();
		result.put("北京", lisi);
		result.put("上海", wangwu);
		return result;
	}

	@ManagedAttribute(description = "250 条记录")
	public List<String> getHistory() {
		return IntStream.rangeClosed(1, 250).mapToObj(i -> "记录 " + i).toList();
	}

	@ManagedAttribute(description = "超过 JavaScript 安全整数的 long")
	public long getTotalBytes() {
		return 9007199254740993L;
	}

	@ManagedAttribute(description = "只能显示 toString() 的对象")
	public Duration getTimeout() {
		return Duration.ofSeconds(3);
	}

	@ManagedAttribute(description = "很长的文本")
	public String getNotes() {
		return "这是一段很长的说明文字，用来查看单元格放不下时的显示效果。".repeat(12) + "\n第二行：<b>不会当作 HTML</b>";
	}

	@ManagedAttribute(description = "3000 行的文本")
	public String getLongLog() {
		return IntStream.rangeClosed(1, 3000).mapToObj(i -> i + "  INFO  处理第 " + i + " 条数据").collect(Collectors.joining("\n"));
	}

	@ManagedAttribute(description = "没有换行的超长文本")
	public String getLongLine() {
		return "abcdefghij".repeat(2000);
	}

	@ManagedAttribute(description = "包含 80 个用户的对象，JSON 很长")
	public Team getTeam() {
		return team;
	}

	@ManagedAttribute(description = "80 个用户的列表")
	public List<User> getMembers() {
		return team.members();
	}

	@ManagedAttribute(description = "每一项都很长的列表")
	public List<String> getLongItems() {
		return List.of("短的一项", "很长的一项。".repeat(200));
	}

	@ManagedAttribute(description = "空字符串")
	public String getRemark() {
		return "";
	}

	@ManagedAttribute(description = "值为 null")
	public String getLastError() {
		return null;
	}

	@ManagedAttribute(description = "空列表")
	public List<String> getBlacklist() {
		return List.of();
	}

	@ManagedAttribute(description = "getter 抛出异常")
	public long getBroken() {
		throw new IllegalStateException("数据库连接已关闭");
	}

	// ---------- 操作 ----------

	@ManagedOperation(description = "添加用户")
	@ManagedOperationParameter(name = "name", description = "姓名")
	@ManagedOperationParameter(name = "age", description = "年龄")
	public boolean addUser(String name, int age) {
		User user = new User(name, age);
		add(List.of(user));
		Notification notification = new Notification("demo.user.added", NAME, sequence.incrementAndGet(), "添加了用户 " + name);
		notification.setUserData(user);
		publisher.sendNotification(notification);
		return true;
	}

	@ManagedOperation(description = "添加用户，年龄默认为 18")
	@ManagedOperationParameter(name = "name", description = "姓名")
	public boolean addUser(String name) {
		add(List.of(new User(name, 18)));
		return true;
	}

	@ManagedOperation(description = "按姓名删除用户，返回是否找到")
	@ManagedOperationParameter(name = "name", description = "姓名")
	public synchronized boolean removeUser(String name) {
		int before = users.size();
		users = users.stream().filter(u -> !u.getName().equals(name)).toList();
		return users.size() < before;
	}

	@ManagedOperation(description = "查询年龄不小于指定值的用户")
	@ManagedOperationParameter(name = "minAge", description = "最小年龄")
	@ManagedOperationParameter(name = "level", description = "级别")
	public List<User> findUsers(int minAge, Level level) {
		return users.stream().filter(u -> u.getAge() >= minAge).toList();
	}

	// 名字不能以 get 开头：Spring 会把 getAdmin() 当成属性 Admin 的 getter
	@ManagedOperation(description = "返回一个对象")
	public User findAdmin() {
		return getAdmin();
	}

	@ManagedOperation(description = "返回很长的列表，超过 5000 条时会被截断")
	@ManagedOperationParameter(name = "count", description = "数量")
	public List<Order> exportOrders(int count) {
		return IntStream.range(0, Math.min(count, 20000))
				.mapToObj(i -> new Order(9007199254740993L + i, new User("用户" + (i + 1), 20 + i % 40),
						List.of(new Order.Item("商品 A", 1), new Order.Item("商品 B", 2))))
				.toList();
	}

	@ManagedOperation(description = "返回内容是 JSON 的字符串")
	public String exportJson() {
		return "{\"id\":9007199254740993,\"names\":[\"李四\",\"a,b:{c}\"],\"empty\":[],\"nested\":{\"price\":1.10}}";
	}

	@ManagedOperation(description = "异步导入：立即返回，1 秒后才生效")
	@ManagedOperationParameter(name = "count", description = "数量")
	public void importAsync(int count) {
		List<User> imported = IntStream.rangeClosed(1, Math.min(count, 500)).mapToObj(i -> new User("导入" + i, 20)).toList();
		CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS).execute(() -> add(imported));
	}

	@ManagedOperation(description = "参数是列表")
	@ManagedOperationParameter(name = "tags", description = "标签")
	public void replaceTags(String[] tags) {
		this.tags = tags;
	}

	@ManagedOperation(description = "清空用户并记录时间")
	public synchronized void reset() {
		users = List.of();
		resetAt = new Date();
	}

	@ManagedOperation(description = "3 秒后返回")
	public String slow() throws InterruptedException {
		Thread.sleep(3000);
		return "完成";
	}

	@ManagedOperation(description = "总是抛出异常")
	public void fail() {
		throw new IllegalArgumentException("演示用的异常");
	}

	@ManagedOperation(description = "参数类型无法输入")
	@ManagedOperationParameter(name = "users", description = "用户列表")
	public void saveUsers(List<User> users) {
		// 只用来演示参数类型无法输入的操作
	}

	@ManagedOperation(description = "参数是对象")
	@ManagedOperationParameter(name = "id", description = "编号")
	@ManagedOperationParameter(name = "user", description = "用户")
	public boolean updateUser(int id, User user) {
		return true;
	}

	private synchronized void add(List<User> added) {
		List<User> next = new ArrayList<>(users);
		next.addAll(added);
		users = List.copyOf(next);
	}
}
