package com.asp.stats;

import com.asp.commons.http.ServiceHttpConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 统计服务本地启动入口。 */
@SpringBootApplication
@Import(ServiceHttpConfiguration.class)
public class StatsApplication {
    public static void main(String[] args) {
        SpringApplication.run(StatsApplication.class, args);
    }
}
