package demo.mbean;

import java.util.List;
import java.util.Map;

/** 名字以 MXBean 结尾的接口，JMX 会提供元素的具体类型，所以 List<String> 可以在页面上编辑 */
public interface SettingsMXBean {

	List<String> getNames();

	void setNames(List<String> names);

	Level getLevel();

	void setLevel(Level level);

	double getRatio();

	void setRatio(double ratio);

	Map<String, Integer> getLimits();

	void setLimits(Map<String, Integer> limits);
}
