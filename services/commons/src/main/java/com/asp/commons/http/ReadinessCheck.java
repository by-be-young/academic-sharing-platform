package com.asp.commons.http;

/** 探测服务本阶段依赖的外部资源。 */
@FunctionalInterface
public interface ReadinessCheck {
    boolean isReady(String traceId);
}
