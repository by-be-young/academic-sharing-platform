package com.asp.search;

import com.asp.commons.web.HttpBaseline;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/** search-service 的独立启动入口。 */
@SpringBootApplication
@Import({HttpBaseline.class, com.asp.commons.security.ServiceSecurity.class})
public class SearchApplication {
    public static void main(String[] args) {
        SpringApplication.run(SearchApplication.class, args);
    }
}
