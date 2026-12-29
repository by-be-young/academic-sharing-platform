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

    /** 相关性打分配置：缺任一键即启动失败，避免静默回退到写死的权重。 */
    @Bean
    RankingConfig rankingConfig(@Value("${asp.search.rank.w1}") double w1,
                                @Value("${asp.search.rank.w2}") double w2,
                                @Value("${asp.search.rank.w3}") double w3,
                                @Value("${asp.search.rank.tau-days}") double tauDays,
                                @Value("${asp.search.rank.max-citation}") double maxCitation,
                                @Value("${asp.search.rank.version}") String version) {
        return new RankingConfig(w1, w2, w3, tauDays, maxCitation, version);
    }
}
