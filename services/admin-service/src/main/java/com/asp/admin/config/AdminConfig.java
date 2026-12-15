package com.asp.admin.config;

import com.asp.admin.application.AdminService;
import com.asp.admin.infrastructure.AdminPersistence;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** admin-service 装配：默认内存模式；asp.admin.persistence=jdbc 启用 MySQL 持久化。 */
@Configuration
public class AdminConfig {

    @Bean
    @ConditionalOnProperty(name = "asp.admin.persistence", havingValue = "jdbc")
    public AdminPersistence adminPersistence(DataSource dataSource, ObjectMapper json) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        return new AdminPersistence(jdbc, new TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(dataSource)), json, Clock.systemUTC());
    }

    @Bean
    public AdminService adminService(ObjectProvider<AdminPersistence> persistence) {
        return new AdminService(Clock.systemUTC(), persistence.getIfAvailable());
    }
}