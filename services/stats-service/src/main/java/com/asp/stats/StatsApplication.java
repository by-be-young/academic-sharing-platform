package com.asp.stats;

import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** stats-service 的独立启动入口。 */
@SpringBootApplication
@Import({HttpBaseline.class, ApiExceptionHandler.class, com.asp.commons.security.ServiceSecurity.class})
public class StatsApplication {
    public static void main(String[] args) {
        SpringApplication.run(StatsApplication.class, args);
    }
}
