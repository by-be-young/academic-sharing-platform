package com.asp.auth.infrastructure;

import com.asp.auth.application.AuthService;
import com.asp.auth.domain.Accounts;
import com.asp.auth.domain.Sessions;
import com.asp.commons.security.JwtTokens;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 认证参数取自环境，口令和签名密钥没有仓库默认值。 */
@Configuration(proxyBeanMethods = false)
public class AuthConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean JwtTokens jwtTokens(Environment env, Clock clock) {
        String serviceToken = env.getRequiredProperty("ASP_SERVICE_TOKEN");
        if (serviceToken.length() < 32) throw new IllegalArgumentException("ASP_SERVICE_TOKEN requires at least 32 characters");
        return new JwtTokens(env.getRequiredProperty("ASP_AUTH_JWT_SECRET"), clock);
    }
    @Bean BCryptPasswordEncoder passwordEncoder(Environment env) {
        return new BCryptPasswordEncoder(env.getProperty("ASP_AUTH_BCRYPT_COST", Integer.class, 12));
    }
    @Bean AuthService authService(Accounts accounts, Sessions sessions, BCryptPasswordEncoder passwords,
                                  JwtTokens jwt, Clock clock, Environment env) {
        Set<String> origins = Arrays.stream(env.getRequiredProperty("ASP_AUTH_ALLOWED_ORIGINS").split(","))
            .map(String::trim).filter(value -> !value.isEmpty()).collect(Collectors.toSet());
        return new AuthService(accounts, sessions, passwords, jwt, clock, origins,
            env.getProperty("ASP_AUTH_LOGIN_FAILURE_LIMIT", Integer.class, 5),
            env.getProperty("ASP_AUTH_LOGIN_SOURCE_ACCOUNT_LIMIT", Integer.class, 10),
            env.getProperty("ASP_AUTH_LOGIN_WINDOW_SECONDS", Long.class, 900L),
            env.getProperty("ASP_AUTH_REGISTRATION_ENABLED", Boolean.class, true));
    }
}
