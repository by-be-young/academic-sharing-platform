package com.asp.search.infrastructure.search;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/** 搜索和就绪检查使用同一个长连接池化 Elasticsearch 客户端。 */
@Configuration(proxyBeanMethods = false)
class ElasticsearchConfiguration {
    @Bean
    RestClient elasticsearchClient(@Value("${asp.elasticsearch.endpoint}") String endpoint,
                                   @Value("${asp.elasticsearch.user}") String user,
                                   @Value("${asp.elasticsearch.password}") String password) {
        var http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        var transport = new JdkClientHttpRequestFactory(http);
        transport.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().baseUrl(endpoint).requestFactory(transport)
                .defaultHeaders(headers -> {
                    if (!user.isBlank()) {
                        headers.setBasicAuth(user, password);
                    }
                }).build();
    }
}
