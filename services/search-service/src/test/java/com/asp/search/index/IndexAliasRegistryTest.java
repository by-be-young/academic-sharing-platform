package com.asp.search.index;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IndexAliasRegistryTest {

    @Test
    @DisplayName("切换到已注册的物理索引后，查询解析到新索引")
    void switchChangesResolvedIndex() {
        IndexAliasRegistry registry = IndexAliasRegistry.defaults();
        registry.registerPhysical("asp_outputs_v2");
        assertThat(registry.resolveForQuery()).isEqualTo("asp_outputs_v1");
        registry.switchTo("asp_outputs_v2");
        assertThat(registry.resolveForQuery()).isEqualTo("asp_outputs_v2");
    }

    @Test
    @DisplayName("目标索引不存在时切换失败，别名保持不变")
    void switchToMissingIndexKeepsAlias() {
        IndexAliasRegistry registry = IndexAliasRegistry.defaults();
        assertThatThrownBy(() -> registry.switchTo("asp_outputs_v9"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(registry.resolveForQuery()).isEqualTo("asp_outputs_v1");
    }

    @Test
    @DisplayName("非法物理名被拒绝且不改变别名")
    void illegalPhysicalNameRejected() {
        IndexAliasRegistry registry = IndexAliasRegistry.defaults();
        assertThatThrownBy(() -> registry.switchTo("asp_outputs_current"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(registry.resolveForQuery()).isEqualTo("asp_outputs_v1");
    }

    @Test
    @DisplayName("切换后可回滚到上一版本")
    void rollbackRestoresPreviousIndex() {
        IndexAliasRegistry registry = IndexAliasRegistry.defaults();
        registry.registerPhysical("asp_outputs_v2");
        registry.switchTo("asp_outputs_v2");
        assertThat(registry.rollback()).isEqualTo("asp_outputs_v1");
        assertThat(registry.resolveForQuery()).isEqualTo("asp_outputs_v1");
        assertThat(registry.hasHistory()).isFalse();
    }
}
