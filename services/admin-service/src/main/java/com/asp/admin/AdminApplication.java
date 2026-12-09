package com.asp.admin;

import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** admin-service 的独立启动入口。 */
@SpringBootApplication
@Import({HttpBaseline.class, ApiExceptionHandler.class, com.asp.commons.security.ServiceSecurity.class})
public class AdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
