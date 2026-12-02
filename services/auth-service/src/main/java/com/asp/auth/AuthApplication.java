package com.asp.auth;

import com.asp.commons.http.ServiceHttpConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 认证服务本地启动入口。 */
@SpringBootApplication
@Import(ServiceHttpConfiguration.class)
public class AuthApplication {
    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
