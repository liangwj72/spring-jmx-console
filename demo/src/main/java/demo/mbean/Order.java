package demo.mbean;

import java.util.List;

public record Order(long id, User user, List<Item> items) {

	public record Item(String name, int count) {
	}
}
