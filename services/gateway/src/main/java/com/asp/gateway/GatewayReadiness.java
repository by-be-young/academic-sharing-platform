package com.asp.gateway;

import com.asp.commons.http.ReadinessCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/** 网关就绪：认证鉴权可用且四个业务服务的自检全部通过。 */
@Component
class GatewayReadiness implements ReadinessCheck {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(800)).build();
    private final List<String> probes;

    GatewayReadiness(@Value("${asp.routes.auth}") String auth, @Value("${asp.routes.scholar}") String scholar,
                     @Value("${asp.routes.search}") String search, @Value("${asp.routes.output}") String output,
                     @Value("${asp.routes.admin}") String admin) {
        this.probes = List.of(auth + "/actuator/health", scholar + "/health/ready", search + "/health/ready",
                output + "/health/ready", admin + "/health/ready");
    }

    @Override
    public boolean isReady(String traceId) {
        for (String probe : probes) {
            try {
                var request = HttpRequest.newBuilder(URI.create(probe)).timeout(Duration.ofSeconds(2))
                        .header("X-Trace-Id", traceId).GET().build();
                if (http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() != 200) {
                    return false;
                }
            } catch (Exception unreachable) {
                return false;
            }
        }
        return true;
    }
}