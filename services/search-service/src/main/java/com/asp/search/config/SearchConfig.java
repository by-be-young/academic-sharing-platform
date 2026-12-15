package com.asp.search.config;

import com.asp.search.index.EsOutputIndex;
import com.asp.search.index.IndexAliasRegistry;
import com.asp.search.index.OutputIndex;
import com.asp.search.index.ProjectionConsumer;
import com.asp.search.query.OutputSearchEngine;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * search-service 的 Spring 装配。
 *
 * <p>asp.search.backend=memory（默认）使用进程内索引（单测/本地演示）；
 * asp.search.backend=es 切换 Elasticsearch 适配器（C1-10 真实投影闭环），
 * 查询引擎与投影消费器 API 不变。
 */
@Configuration
public class SearchConfig {

    @Bean
    public IndexAliasRegistry indexAliasRegistry() {
        return IndexAliasRegistry.defaults();
    }

    @Bean
    public OutputIndex outputIndex(Environment env, IndexAliasRegistry registry,
                                   ObjectProvider<JdbcTemplate> jdbc, ObjectMapper json) {
        String backend = env.getProperty("asp.search.backend", "memory");
        if ("es".equals(backend)) {
            String endpoint = env.getProperty("asp.search.es-endpoint", "http://127.0.0.1:9200");
            return new EsOutputIndex(endpoint, registry, jdbc.getObject(), json);
        }
        return new OutputIndex();
    }

    @Bean
    public ProjectionConsumer projectionConsumer(OutputIndex index) {
        return new ProjectionConsumer(index, 5);
    }

    @Bean
    public OutputSearchEngine outputSearchEngine(OutputIndex index, IndexAliasRegistry registry) {
        return new OutputSearchEngine(index, registry);
    }
}