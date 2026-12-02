package com.asp.gateway;

import com.asp.commons.http.ReadinessCheck;
import com.asp.commons.http.TraceFilter;
import com.asp.gateway.api.GatewayRoutes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.time.Duration;

/** 聚合本地最小链路中的学者服务和检索服务就绪状态。 */
@Configuration(proxyBeanMethods = false)
public class GatewayReadinessConfiguration {
    @Bean
    ReadinessCheck scholar(GatewayRoutes routes) {
        return downstream(routes.scholar());
    }

    @Bean
    ReadinessCheck search(GatewayRoutes routes) {
        return downstream(routes.search());
    }

    private static ReadinessCheck downstream(URI origin) {
        var transport = new SimpleClientHttpRequestFactory();
        transport.setConnectTimeout(Duration.ofSeconds(2));
        transport.setReadTimeout(Duration.ofSeconds(3));
        var client = RestClient.builder().baseUrl(origin.toString()).requestFactory(transport).build();
        return traceId -> {
            try {
                var health = client.get().uri("/health/ready").header(TraceFilter.HEADER, traceId)
                        .retrieve().body(HealthStatus.class);
                return health != null && "UP".equals(health.status());
            } catch (RestClientException unavailable) {
                return false;
            }
        };
    }

    private record HealthStatus(String status) {
    }
}
