package com.asp.commons.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** 业务服务和网关显式导入的认证配置，凭据不足时启动失败。 */
@Configuration(proxyBeanMethods = false)
public class ServiceSecurity {
    @Bean
    IdentityFilter identityFilter(Environment env, ObjectMapper json) {
        return new IdentityFilter(new RemoteIdentityVerifier(
            new JwtTokens(env.getRequiredProperty("ASP_AUTH_JWT_SECRET"), Clock.systemUTC()),
            env.getRequiredProperty("ASP_SERVICE_TOKEN"),
            env.getProperty("ASP_AUTH_URL", "http://127.0.0.1:8081"), json), json);
    }
}
