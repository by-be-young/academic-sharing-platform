package com.asp.scholar.infrastructure.persistence;

import com.asp.commons.http.ReadinessCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** 用应用账号执行只读 SELECT 1，验证 MySQL 认证及查询。 */
@Component("mysql")
public class MySqlReadiness implements ReadinessCheck {
    private final String url;
    private final Properties properties = new Properties();

    public MySqlReadiness(@Value("${asp.mysql.url}") String url,
                          @Value("${asp.mysql.user}") String user,
                          @Value("${asp.mysql.password}") String password) {
        this.url = url;
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "2000");
        properties.setProperty("socketTimeout", "2000");
    }

    @Override
    public boolean isReady(String traceId) {
        try (var connection = DriverManager.getConnection(url, properties);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT 1")) {
            return result.next() && result.getInt(1) == 1;
        } catch (SQLException unavailable) {
            return false;
        }
    }
}
