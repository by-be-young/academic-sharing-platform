package com.asp.scholar;

import com.asp.commons.http.ServiceHttpConfiguration;
import com.asp.commons.security.ServiceAuthorizationConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 学者服务本地启动入口。 */
@SpringBootApplication
@Import({ServiceHttpConfiguration.class, ServiceAuthorizationConfiguration.class})
public class ScholarApplication {
    public static void main(String[] args) {
        SpringApplication.run(ScholarApplication.class, args);
    }
}
