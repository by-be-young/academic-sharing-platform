package com.asp.gateway;

import com.asp.commons.http.ServiceHttpConfiguration;
import com.asp.gateway.api.GatewayRoutes;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

/** API 网关本地启动入口。 */
@SpringBootApplication
@EnableConfigurationProperties(GatewayRoutes.class)
@Import(ServiceHttpConfiguration.class)
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
