package demo.mbean;

/** 可以互相引用，用于演示循环引用 */
public class User {

	private final String name;
	private final int age;
	private User friend;

	public User(String name, int age) {
		this.name = name;
		this.age = age;
	}

	public String getName() {
		return name;
	}

	public int getAge() {
		return age;
	}

	public User getFriend() {
		return friend;
	}

	public void setFriend(User friend) {
		this.friend = friend;
	}
}
