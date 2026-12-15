package com.asp.scholar;

import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** scholar-service 的独立启动入口。 */
@SpringBootApplication
@Import({HttpBaseline.class, ApiExceptionHandler.class, com.asp.commons.security.ServiceSecurity.class})
public class ScholarApplication {
    public static void main(String[] args) {
        SpringApplication.run(ScholarApplication.class, args);
    }
}
