package com.asp.gateway;

import com.asp.commons.http.ServiceHttpConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** gateway 的独立启动入口。 */
@SpringBootApplication
@Import({ServiceHttpConfiguration.class, com.asp.commons.security.ServiceSecurity.class})
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
