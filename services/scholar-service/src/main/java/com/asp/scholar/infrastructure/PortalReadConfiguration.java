package com.asp.scholar.infrastructure;

import com.asp.scholar.application.ScholarPortalService;
import com.asp.scholar.application.ScholarReadPort;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** 门户只读装配：端口实现、时钟与板块新鲜度阈值。 */
@Configuration(proxyBeanMethods = false)
public class PortalReadConfiguration {

    @Bean
    ScholarReadPort scholarReadPort(JdbcTemplate jdbc) {
        return new JdbcScholarReadAdapter(jdbc);
    }

    @Bean
    ScholarPortalService scholarPortalService(ScholarReadPort port,
            @Value("${asp.portal.stale-after:PT168H}") Duration staleAfter) {
        return new ScholarPortalService(port, Clock.systemUTC(), staleAfter);
    }
}
