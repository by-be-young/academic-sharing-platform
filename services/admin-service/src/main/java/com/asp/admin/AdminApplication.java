package com.asp.admin;

import com.asp.commons.http.ServiceHttpConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 管理服务本地启动入口。 */
@SpringBootApplication
@Import(ServiceHttpConfiguration.class)
public class AdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
