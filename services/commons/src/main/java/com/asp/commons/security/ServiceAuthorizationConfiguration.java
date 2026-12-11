package com.asp.commons.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 为业务服务注册注解式授权拦截器，并提供统一的认证服务客户端。 */
@Configuration(proxyBeanMethods = false)
public class ServiceAuthorizationConfiguration {
    @Bean
    AuthorityClient authority(ObjectMapper json,
            @Value("${ASP_AUTH_SERVICE_URL:http://127.0.0.1:8081}") URI origin,
            @Value("${ASP_AUTH_JWT_PUBLIC_KEY:}") String publicKey,
            @Value("${ASP_AUTH_SERVICE_KEY:}") String serviceKey) {
        return new AuthorityClient(origin, new JwtTokens(json, Clock.systemUTC(), publicKey, ""), serviceKey);
    }

    @Bean
    WebMvcConfigurer serviceAccess(AuthorityClient authority) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new ServiceAccessInterceptor(authority));
            }
        };
    }
}
