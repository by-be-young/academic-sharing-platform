package com.asp.search.index;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 逻辑别名到物理索引的解析与切换。
 *
 * <p>约束（对应 SPEC-SRCH-001 的别名切换与回滚要求）：
 * <ul>
 *   <li>查询只认逻辑别名，不出现物理索引名；</li>
 *   <li>切换前校验目标索引存在且命名合法，否则抛异常且别名不变（失败不动）；</li>
 *   <li>切换保留历史，{@link #rollback()} 可回到上一个物理索引。</li>
 * </ul>
 */
public class IndexAliasRegistry {

    public static final String DEFAULT_ALIAS = "asp_outputs";
    private static final Pattern PHYSICAL = Pattern.compile("^asp_outputs_v\\d+$");

    private final String alias;
    private final Map<String, Boolean> physicalIndexes = new ConcurrentHashMap<>();
    private final Deque<String> history = new ArrayDeque<>();
    private volatile String current;

    public IndexAliasRegistry(String alias, String initialPhysical) {
        this.alias = alias;
        this.current = initialPhysical;
        physicalIndexes.put(initialPhysical, true);
    }

    public static IndexAliasRegistry defaults() {
        return new IndexAliasRegistry(DEFAULT_ALIAS, "asp_outputs_v1");
    }

    public String alias() {
        return alias;
    }

    /** 查询路径唯一入口：只暴露别名解析结果，调用方不感知物理名。 */
    public String resolveForQuery() {
        return current;
    }

    public void registerPhysical(String physical) {
        if (!PHYSICAL.matcher(physical).matches()) {
            throw new IllegalArgumentException("非法物理索引名: " + physical);
        }
        physicalIndexes.put(physical, true);
    }

    /** 重建完成后的原子切换；校验失败时别名保持不变。 */
    public synchronized void switchTo(String physical) {
        if (!PHYSICAL.matcher(physical).matches()) {
            throw new IllegalArgumentException("非法物理索引名: " + physical);
        }
        if (!physicalIndexes.containsKey(physical)) {
            throw new IllegalStateException("目标索引不存在: " + physical);
        }
        if (physical.equals(current)) {
            return;
        }
        history.push(current);
        current = physical;
    }

    /** 切换失败或校验不通过时回滚到上一物理索引；无可回滚时抛异常。 */
    public synchronized String rollback() {
        if (history.isEmpty()) {
            throw new IllegalStateException("没有可回滚的索引版本");
        }
        current = history.pop();
        return current;
    }

    public boolean hasHistory() {
        return !history.isEmpty();
    }
}
