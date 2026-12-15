package com.asp.commons.http;

import com.asp.commons.web.HttpBaseline;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** 显式装配各服务共用的 HTTP 基线：一处追踪、一处错误信封、一处健康入口。 */
@Configuration(proxyBeanMethods = false)
@Import({HttpBaseline.class, HealthController.class})
public class ServiceHttpConfiguration {
}