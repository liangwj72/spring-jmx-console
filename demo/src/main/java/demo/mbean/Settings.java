package demo.mbean;

import java.util.List;
import java.util.Map;

import javax.management.ObjectName;

import org.springframework.jmx.export.naming.SelfNaming;
import org.springframework.stereotype.Component;

/** 实现 MXBean 接口的例子，Spring 会自动注册它 */
@Component
public class Settings implements SettingsMXBean, SelfNaming {

	private volatile List<String> names = List.of("北京", "上海");
	private volatile Level level = Level.NORMAL;
	private volatile double ratio = 0.5;
	private volatile Map<String, Integer> limits = Map.of("max", 5);

	@Override
	public ObjectName getObjectName() throws javax.management.MalformedObjectNameException {
		return new ObjectName("demo:type=Settings");
	}

	@Override
	public List<String> getNames() {
		return names;
	}

	@Override
	public void setNames(List<String> names) {
		this.names = names;
	}

	@Override
	public Level getLevel() {
		return level;
	}

	@Override
	public void setLevel(Level level) {
		this.level = level;
	}

	@Override
	public double getRatio() {
		return ratio;
	}

	@Override
	public void setRatio(double ratio) {
		this.ratio = ratio;
	}

	@Override
	public Map<String, Integer> getLimits() {
		return limits;
	}

	@Override
	public void setLimits(Map<String, Integer> limits) {
		this.limits = limits;
	}
}
