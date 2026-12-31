package it;

import java.util.List;

import org.springframework.jmx.export.annotation.ManagedAttribute;
import org.springframework.jmx.export.annotation.ManagedOperation;
import org.springframework.jmx.export.annotation.ManagedResource;

/** 用 Spring 注解暴露的 MBean */
@ManagedResource(objectName = "it:type=Counter", description = "计数器")
public class Counter {

    public enum Mode {
        UP, DOWN
    }

    private int count = 1;
    private Mode mode = Mode.UP;

    @ManagedAttribute(description = "当前值")
    public int getCount() {
        return count;
    }

    @ManagedAttribute
    public void setCount(int count) {
        this.count = count;
    }

    @ManagedAttribute
    public Mode getMode() {
        return mode;
    }

    @ManagedAttribute
    public void setMode(Mode mode) {
        this.mode = mode;
    }

    @ManagedAttribute
    public List<Long> getHistory() {
        return List.of(1L, 2L);
    }

    @ManagedOperation(description = "增加")
    public int add(int amount) {
        return count += amount;
    }

    @ManagedOperation
    public void fail() {
        throw new IllegalStateException("演示用的异常");
    }
}
