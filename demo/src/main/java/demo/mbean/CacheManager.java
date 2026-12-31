package demo.mbean;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.management.Attribute;
import javax.management.AttributeList;
import javax.management.AttributeNotFoundException;
import javax.management.DynamicMBean;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanParameterInfo;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;
import javax.management.ReflectionException;

import org.springframework.jmx.export.naming.SelfNaming;
import org.springframework.stereotype.Component;

/** 在运行时决定有哪些属性和操作的例子。操作很多，用来查看页面的过滤和滚动 */
@Component
public class CacheManager implements DynamicMBean, SelfNaming {

	private static final int REGIONS = 32;
	private static final String WARM_UP = "warmUpRegion";

	private final AtomicInteger size = new AtomicInteger(128);
	private final AtomicLong hits = new AtomicLong(1024);

	@Override
	public ObjectName getObjectName() throws MalformedObjectNameException {
		return new ObjectName("demo:type=CacheManager,name=main");
	}

	@Override
	public MBeanInfo getMBeanInfo() {
		MBeanAttributeInfo[] attributes = {
				new MBeanAttributeInfo("Size", "int", "缓存数量", true, false, false),
				new MBeanAttributeInfo("Hits", "long", "命中次数，每次读取都会变化", true, false, false) };
		List<MBeanOperationInfo> operations = new ArrayList<>();
		operations.add(new MBeanOperationInfo("clearAll", "清空缓存", null, "void", MBeanOperationInfo.ACTION));
		MBeanParameterInfo[] parameters = { new MBeanParameterInfo("size", "int", "数量") };
		for (int i = 1; i <= REGIONS; i++) {
			operations.add(new MBeanOperationInfo(WARM_UP + i, "预热分区 " + i, parameters, "int", MBeanOperationInfo.ACTION));
		}
		return new MBeanInfo(CacheManager.class.getName(), "有 30 多个操作的 MBean", attributes, null, operations.toArray(MBeanOperationInfo[]::new), null);
	}

	@Override
	public Object getAttribute(String name) throws AttributeNotFoundException {
		return switch (name) {
			case "Size" -> size.get();
			case "Hits" -> hits.addAndGet(7);
			default -> throw new AttributeNotFoundException(name);
		};
	}

	@Override
	public Object invoke(String operation, Object[] params, String[] signature) throws ReflectionException {
		if (operation.equals("clearAll")) {
			size.set(0);
			return null;
		}
		if (operation.startsWith(WARM_UP)) return size.addAndGet((Integer) params[0]);
		throw new ReflectionException(new NoSuchMethodException(operation));
	}

	@Override
	public void setAttribute(Attribute attribute) throws AttributeNotFoundException {
		throw new AttributeNotFoundException("没有可写的属性：" + attribute.getName());
	}

	@Override
	public AttributeList getAttributes(String[] names) {
		AttributeList result = new AttributeList();
		for (String name : names) {
			try {
				result.add(new Attribute(name, getAttribute(name)));
			} catch (AttributeNotFoundException e) {
				// 按 JMX 的约定，读取失败的属性不返回
			}
		}
		return result;
	}

	@Override
	public AttributeList setAttributes(AttributeList attributes) {
		return new AttributeList();
	}
}
