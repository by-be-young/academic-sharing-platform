package com.asp.search;

import com.asp.commons.http.ServiceHttpConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** 检索服务本地启动入口。 */
@SpringBootApplication
@Import(ServiceHttpConfiguration.class)
public class SearchApplication {
    public static void main(String[] args) {
        SpringApplication.run(SearchApplication.class, args);
    }
}
