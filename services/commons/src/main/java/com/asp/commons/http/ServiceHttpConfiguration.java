package com.asp.commons.http;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** 显式装配各服务共用的 HTTP 基线。 */
@Configuration(proxyBeanMethods = false)
@Import({TraceFilter.class, ServiceErrorController.class, HealthController.class})
public class ServiceHttpConfiguration {
}
