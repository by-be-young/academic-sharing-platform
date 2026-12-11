package com.asp.output;

import com.asp.commons.http.ServiceHttpConfiguration;
import com.asp.commons.security.ServiceAuthorizationConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 成果服务本地启动入口。 */
@SpringBootApplication
@Import({ServiceHttpConfiguration.class, ServiceAuthorizationConfiguration.class})
public class OutputApplication {
    public static void main(String[] args) {
        SpringApplication.run(OutputApplication.class, args);
    }
}
