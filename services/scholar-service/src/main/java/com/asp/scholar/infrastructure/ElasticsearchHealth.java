package com.asp.scholar.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/** 访问真实 ES 集群健康端点，黄灯允许本地单节点服务。 */
@Component("elasticsearch")
public class ElasticsearchHealth implements HealthIndicator {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper json;
    private final HttpRequest check;

    public ElasticsearchHealth(ObjectMapper json, @Value("${asp.elasticsearch-url}") String endpoint) {
        this.json = json;
        check = HttpRequest.newBuilder(URI.create(endpoint).resolve("/_cluster/health"))
            .timeout(Duration.ofSeconds(3)).GET().build();
    }

    @Override
    public Health health() {
        try {
            HttpResponse<String> response = client.send(check, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonNode status = json.readTree(response.body()).path("status");
                if ("green".equals(status.asText()) || "yellow".equals(status.asText())) {
                    return Health.up().build();
                }
            }
        } catch (IOException e) {
            return Health.down().build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Health.down().build();
    }
}
