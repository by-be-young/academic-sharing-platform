package com.asp.scholar.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;

/**
 * 单板块状态：ready 为新鲜数据，stale 为过期但可继续展示，unavailable 表示本次读取失败。
 * state 直接使用契约枚举值，dataAsOf 在不可用时为 null。
 */
public record PanelState(String state, Instant dataAsOf) {
    public static final String READY = "ready";
    public static final String STALE = "stale";
    public static final String UNAVAILABLE = "unavailable";

    public static PanelState ready(Instant asOf) {
        return new PanelState(READY, asOf);
    }

    public static PanelState stale(Instant asOf) {
        return new PanelState(STALE, asOf);
    }

    public static PanelState unavailable() {
        return new PanelState(UNAVAILABLE, null);
    }

    /** 仅供内部判断，不序列化到响应，保持契约外形的两个字段。 */
    @JsonIgnore
    public boolean isUnavailable() {
        return UNAVAILABLE.equals(state);
    }
}
