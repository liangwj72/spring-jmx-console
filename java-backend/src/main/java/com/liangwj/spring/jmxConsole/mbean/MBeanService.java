package com.liangwj.spring.jmxConsole.mbean;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.management.Attribute;
import javax.management.Descriptor;
import javax.management.InstanceNotFoundException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanParameterInfo;
import javax.management.MBeanServer;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;

import com.google.gson.JsonElement;
import com.google.gson.annotations.JsonAdapter;
import com.liangwj.spring.jmxConsole.http.ApiException;
import com.liangwj.spring.jmxConsole.json.OmitNull;
import com.liangwj.spring.jmxConsole.mbean.InputType.InvalidInputException;
import com.liangwj.spring.jmxConsole.mbean.MBeanDetail.AttributeInfo;
import com.liangwj.spring.jmxConsole.mbean.MBeanDetail.NotificationInfo;
import com.liangwj.spring.jmxConsole.mbean.MBeanDetail.OperationInfo;
import com.liangwj.spring.jmxConsole.mbean.MBeanDetail.ParameterInfo;

/** 读取和操作 MBean */
public class MBeanService {

    /** @param value 没有返回值的操作为 null */
    public record InvokeResult(long durationMs, @JsonAdapter(value = OmitNull.class, nullSafe = false) Value value) {
    }

    private static final Set<String> BUILTIN_DOMAINS = Set.of("java.lang", "java.nio", "java.util.logging", "com.sun.management",
            "jdk.management.jfr", "JMImplementation", "Catalina", "org.springframework.boot");
    /** JDK 自动填写的说明，没有意义 */
    private static final Set<String> DEFAULT_DESCRIPTIONS = Set.of("Information on the management interface of the MBean",
            "Attribute exposed for management", "Operation exposed for management");
    private static final int MAX_DESCRIPTOR_LENGTH = 500;

    private final MBeanServer server;

    public MBeanService(MBeanServer server) {
        this.server = server;
    }

    // ---------- 元数据 ----------

    public List<MBeanSummary> list() {
        List<MBeanSummary> result = new ArrayList<>();
        for (ObjectName name : server.queryNames(null, null)) {
            boolean builtin = isBuiltin(name.getDomain());
            try {
                MBeanInfo info = server.getMBeanInfo(name);
                result.add(new MBeanSummary(name.toString(), info.getClassName(), info.getAttributes().length, operations(info).size(),
                        description(info.getDescription(), ""), builtin));
            } catch (InstanceNotFoundException e) {
                // 刚刚被注销
            } catch (Exception | LinkageError e) {
                result.add(new MBeanSummary(name.toString(), "", 0, 0, "读取失败：" + Errors.describe(e), builtin));
            }
        }
        result.sort(Comparator.comparing(MBeanSummary::name));
        return result;
    }

    private static boolean isBuiltin(String domain) {
        // 同一个 JVM 中有多个内嵌 Tomcat 时，名字为 Tomcat-1
        return BUILTIN_DOMAINS.contains(domain) || domain.startsWith("Tomcat");
    }

    public MBeanDetail detail(String name) {
        ObjectName objectName = find(name);
        MBeanInfo info = info(objectName);
        ClassLoader[] loaders = loaders(objectName);
        List<AttributeInfo> attributes = Arrays.stream(info.getAttributes()).map(a -> attribute(a, loaders)).toList();
        List<OperationInfo> operations = operations(info).stream().map(o -> operation(o, loaders)).toList();
        List<NotificationInfo> notifications = Arrays.stream(info.getNotifications())
                .map(n -> new NotificationInfo(List.of(n.getNotifTypes()), description(n.getDescription(), n.getName()))).toList();
        return new MBeanDetail(objectName.toString(), info.getClassName(), description(info.getDescription(), ""), attributes, operations,
                notifications, descriptor(info.getDescriptor()));
    }

    private static AttributeInfo attribute(MBeanAttributeInfo a, ClassLoader[] loaders) {
        InputType input = inputType(a.getType(), a.getDescriptor(), loaders);
        Editor editor = a.isWritable() ? input.editor() : null;
        String reason = a.isWritable() && editor == null ? input.notEditableReason(a.getType()) : null;
        return new AttributeInfo(a.getName(), InputType.displayName(a.getType()), description(a.getDescription(), a.getName()), a.isReadable(),
                a.isWritable(), editor, descriptor(a.getDescriptor()), reason);
    }

    private static OperationInfo operation(MBeanOperationInfo o, ClassLoader[] loaders) {
        List<ParameterInfo> parameters = Arrays.stream(o.getSignature())
                .map(p -> new ParameterInfo(p.getName(), InputType.displayName(p.getType()), description(p.getDescription(), p.getName()),
                        inputType(p.getType(), p.getDescriptor(), loaders).editor()))
                .toList();
        String impact = switch (o.getImpact()) {
            case MBeanOperationInfo.ACTION -> "ACTION";
            case MBeanOperationInfo.INFO -> "INFO";
            case MBeanOperationInfo.ACTION_INFO -> "ACTION_INFO";
            default -> "UNKNOWN";
        };
        return new OperationInfo(o.getName(), description(o.getDescription(), o.getName()), InputType.displayName(o.getReturnType()), parameters,
                impact, descriptor(o.getDescriptor()));
    }

    /** Spring 会把属性的 getter 和 setter 也列为操作，它们已经显示为属性 */
    private static List<MBeanOperationInfo> operations(MBeanInfo info) {
        return Arrays.stream(info.getOperations()).filter(o -> {
            Object role = o.getDescriptor().getFieldValue("role");
            return !"getter".equals(role) && !"setter".equals(role);
        }).toList();
    }

    private static InputType inputType(String type, Descriptor descriptor, ClassLoader[] loaders) {
        return InputType.of(type, descriptor.getFieldValue("originalType") instanceof String s ? s : null, loaders);
    }

    /** 没有写说明时，JDK 和 Spring 会填入名字或固定的文字 */
    private static String description(String text, String name) {
        return text == null || text.equalsIgnoreCase(name) || DEFAULT_DESCRIPTIONS.contains(text) ? "" : text;
    }

    private static Map<String, String> descriptor(Descriptor descriptor) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String field : descriptor.getFieldNames()) {
            Object value = descriptor.getFieldValue(field);
            String text = value instanceof Object[] array ? Arrays.deepToString(array) : String.valueOf(value);
            result.put(field, text.length() > MAX_DESCRIPTOR_LENGTH ? text.substring(0, MAX_DESCRIPTOR_LENGTH) + "…" : text);
        }
        return result;
    }

    // ---------- 属性 ----------

    /** 所有可读属性的摘要。逐个读取，很多 JVM 属性抛出异常是正常现象 */
    public Map<String, Value> readAttributes(String name) {
        ObjectName objectName = find(name);
        boolean scan = needsScan(objectName);
        Map<String, Value> result = new LinkedHashMap<>();
        for (MBeanAttributeInfo a : info(objectName).getAttributes()) {
            if (!a.isReadable()) continue;
            Value value;
            try {
                value = ValueConverter.summary(server.getAttribute(objectName, a.getName()), scan);
            } catch (Exception | LinkageError e) {
                value = Value.error(Errors.describe(e));
            }
            result.put(a.getName(), value);
        }
        return result;
    }

    public Value readValue(String name, String attribute) {
        ObjectName objectName = find(name);
        findAttribute(objectName, attribute);
        try {
            return ValueConverter.full(server.getAttribute(objectName, attribute), needsScan(objectName));
        } catch (Exception | LinkageError e) {
            return Value.error(Errors.describe(e));
        }
    }

    public void setAttribute(String name, String attribute, JsonElement input) {
        ObjectName objectName = find(name);
        MBeanAttributeInfo info = findAttribute(objectName, attribute);
        InputType type = inputType(info.getType(), info.getDescriptor(), loaders(objectName));
        if (!info.isWritable() || type.editor() == null) throw new ApiException(400, "NOT_EDITABLE", "属性 " + attribute + " 不能编辑");
        try {
            server.setAttribute(objectName, new Attribute(attribute, type.parse(input)));
        } catch (InvalidInputException e) {
            throw new ApiException(400, "INVALID_VALUE", e.getMessage());
        } catch (Exception | LinkageError e) {
            throw new ApiException(500, "ATTRIBUTE_FAILED", Errors.describe(e));
        }
    }

    private MBeanAttributeInfo findAttribute(ObjectName name, String attribute) {
        return Arrays.stream(info(name).getAttributes()).filter(a -> a.getName().equals(attribute)).findFirst()
                .orElseThrow(() -> new ApiException(404, "ATTRIBUTE_NOT_FOUND", "属性不存在：" + attribute));
    }

    // ---------- 操作 ----------

    /** @param signature 参数类型列表，与 {@link #detail} 返回的写法相同 */
    public InvokeResult invoke(String name, String operation, List<String> signature, List<JsonElement> args) {
        ObjectName objectName = find(name);
        MBeanOperationInfo info = operations(info(objectName)).stream()
                .filter(o -> o.getName().equals(operation)
                        && Arrays.stream(o.getSignature()).map(p -> InputType.displayName(p.getType())).toList().equals(signature))
                .findFirst()
                .orElseThrow(() -> new ApiException(404, "OPERATION_NOT_FOUND", "操作不存在：" + operation + "(" + String.join(", ", signature) + ")"));
        MBeanParameterInfo[] parameters = info.getSignature();
        if (args.size() != parameters.length) throw new ApiException(400, "INVALID_VALUE", "参数的数量不正确");
        Object[] values = new Object[parameters.length];
        String[] types = new String[parameters.length];
        ClassLoader[] loaders = loaders(objectName);
        for (int i = 0; i < parameters.length; i++) {
            MBeanParameterInfo p = parameters[i];
            InputType type = inputType(p.getType(), p.getDescriptor(), loaders);
            if (type.editor() == null) throw new ApiException(400, "INVALID_VALUE", "参数 " + p.getName() + " 的类型无法输入");
            try {
                values[i] = type.parse(args.get(i));
            } catch (InvalidInputException e) {
                throw new ApiException(400, "INVALID_VALUE", "参数 " + p.getName() + "：" + e.getMessage());
            }
            types[i] = p.getType();
        }
        long start = System.nanoTime();
        Object result;
        try {
            result = server.invoke(objectName, operation, values, types);
        } catch (Exception | LinkageError e) {
            throw new ApiException(500, "OPERATION_FAILED", Errors.describe(e));
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        return new InvokeResult(durationMs, info.getReturnType().equals("void") ? null : ValueConverter.full(result, needsScan(objectName)));
    }

    // ---------- 公共 ----------

    ObjectName find(String name) {
        try {
            ObjectName objectName = new ObjectName(name);
            if (!objectName.isPattern() && server.isRegistered(objectName)) return objectName;
        } catch (MalformedObjectNameException e) {
            // 与不存在同样处理
        }
        throw notFound(name);
    }

    private MBeanInfo info(ObjectName name) {
        try {
            return server.getMBeanInfo(name);
        } catch (InstanceNotFoundException e) {
            throw notFound(name.toString());
        } catch (Exception | LinkageError e) {
            throw new ApiException(500, "MBEAN_FAILED", Errors.describe(e));
        }
    }

    private static ApiException notFound(String name) {
        return new ApiException(404, "MBEAN_NOT_FOUND", "MBean 不存在：" + name);
    }

    private static boolean needsScan(ObjectName name) {
        return Redactor.needsScan(name.getCanonicalName());
    }

    private ClassLoader[] loaders(ObjectName name) {
        ClassLoader own = null;
        try {
            own = server.getClassLoaderFor(name);
        } catch (InstanceNotFoundException e) {
            // 刚刚被注销，后面的步骤会报告
        }
        return Arrays.stream(new ClassLoader[] { own, Thread.currentThread().getContextClassLoader(), MBeanService.class.getClassLoader() })
                .filter(Objects::nonNull).distinct().toArray(ClassLoader[]::new);
    }
}
