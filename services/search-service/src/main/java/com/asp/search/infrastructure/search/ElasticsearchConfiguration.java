package com.asp.search.infrastructure.search;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/** 搜索和就绪检查使用同一 Elasticsearch 连接配置。 */
@Configuration(proxyBeanMethods = false)
class ElasticsearchConfiguration {
    @Bean
    RestClient elasticsearchClient(@Value("${asp.elasticsearch.endpoint}") String endpoint,
                                   @Value("${asp.elasticsearch.user}") String user,
                                   @Value("${asp.elasticsearch.password}") String password) {
        var transport = new SimpleClientHttpRequestFactory();
        transport.setConnectTimeout(Duration.ofSeconds(2));
        transport.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().baseUrl(endpoint).requestFactory(transport)
                .defaultHeaders(headers -> {
                    if (!user.isBlank()) {
                        headers.setBasicAuth(user, password);
                    }
                }).build();
    }
}
