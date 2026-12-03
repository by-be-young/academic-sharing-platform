package com.asp.auth;

import com.asp.auth.infrastructure.Accounts;
import com.asp.commons.security.JwtTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 装配签发密钥、时钟及受配置控制的账号初始化入口。 */
@Configuration(proxyBeanMethods = false)
public class AuthConfiguration {
    @Bean
    Clock authClock() { return Clock.systemUTC(); }

    @Bean
    BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(); }

    @Bean
    JwtTokens jwt(ObjectMapper json, Clock clock, @Value("${ASP_AUTH_JWT_PUBLIC_KEY:}") String publicKey,
                 @Value("${ASP_AUTH_JWT_PRIVATE_KEY:}") String privateKey) {
        return new JwtTokens(json, clock, publicKey, privateKey);
    }

    @Bean
    ApplicationRunner initializeAdministrator(Accounts accounts,
            @Value("${ASP_AUTH_BOOTSTRAP_USERNAME:}") String username,
            @Value("${ASP_AUTH_BOOTSTRAP_PASSWORD_HASH:}") String hash) {
        return arguments -> {
            if (username.isBlank() && hash.isBlank()) {
                return;
            }
            if (username.isBlank() || username.length() > 128
                    || !hash.matches("[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}")) {
                throw new IllegalArgumentException("Configure an administrator username and a BCrypt hash");
            }
            accounts.initialize(username, hash);
        };
    }
}
