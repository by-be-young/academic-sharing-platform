package com.asp.search.infrastructure.search;

import com.asp.commons.http.ReadinessCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** 通过 Elasticsearch 的集群健康 API 检查搜索依赖。 */
@Component("elasticsearch")
public class ElasticsearchReadiness implements ReadinessCheck {
    private final RestClient client;

    public ElasticsearchReadiness(@Value("${asp.elasticsearch.endpoint}") String endpoint,
                                  @Value("${asp.elasticsearch.user}") String user,
                                  @Value("${asp.elasticsearch.password}") String password) {
        var transport = new SimpleClientHttpRequestFactory();
        transport.setConnectTimeout(Duration.ofSeconds(2));
        transport.setReadTimeout(Duration.ofSeconds(2));
        client = RestClient.builder().baseUrl(endpoint).requestFactory(transport)
                .defaultHeaders(headers -> {
                    if (!user.isBlank()) {
                        headers.setBasicAuth(user, password);
                    }
                }).build();
    }

    @Override
    public boolean isReady(String traceId) {
        try {
            var health = client.get().uri("/_cluster/health").retrieve().body(ClusterHealth.class);
            // 单节点本地集群可因副本未分配处于 yellow。
            return health != null && ("green".equals(health.status()) || "yellow".equals(health.status()));
        } catch (RestClientException unavailable) {
            return false;
        }
    }

    private record ClusterHealth(String status) {
    }
}
