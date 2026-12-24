package com.asp.scholar;

import com.asp.commons.http.ServiceHttpConfiguration;
import com.asp.commons.web.ApiExceptionHandler;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 学者服务本地启动入口。 */
@SpringBootApplication
@Import({ServiceHttpConfiguration.class, ApiExceptionHandler.class})
public class ScholarApplication {
    public static void main(String[] args) {
        SpringApplication.run(ScholarApplication.class, args);
    }
}
