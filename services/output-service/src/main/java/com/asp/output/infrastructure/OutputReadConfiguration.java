package com.asp.output.infrastructure;

import com.asp.output.application.OutputReadPort;
import com.asp.output.application.OutputReadService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** 成果只读装配：端口实现与用例。 */
@Configuration(proxyBeanMethods = false)
public class OutputReadConfiguration {

    @Bean
    OutputReadPort outputReadPort(JdbcTemplate jdbc) {
        return new JdbcOutputReadAdapter(jdbc);
    }

    @Bean
    OutputReadService outputReadService(OutputReadPort port) {
        return new OutputReadService(port);
    }
}
