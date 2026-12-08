package com.asp.scholar.infrastructure;

import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ClaimService;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.infrastructure.persistence.JdbcClaimDatabase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class ClaimConfiguration {
    @Bean
    Identity claimIdentity(RestClient.Builder builder, @Value("${asp.claim.auth-url}") String url) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(3));
        return new AuthIdentity(builder.baseUrl(url).requestFactory(requests).build());
    }

    @Bean
    ClaimService claimService(ObjectMapper json, @Value("${asp.mysql.url}") String url,
                              @Value("${asp.mysql.user}") String user, @Value("${asp.mysql.password}") String password,
                              @Value("${asp.claim.private-key}") String key, @Value("${asp.claim.private-dir}") Path root) {
        var cipher = new PrivateCipher(key);
        var db = new JdbcClaimDatabase(url, user, password, json, cipher);
        return new ClaimService(db, new PrivateFileStore(root, cipher), json, Clock.systemUTC());
    }

    @Bean
    Maintenance claimMaintenance(ClaimService service) {
        return new Maintenance(service);
    }

    record Maintenance(ClaimService service) {
        @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
        void expireAndPrune() {
            try {
                service.expireDueClaims();
                service.prunePrivateData();
            } catch (ClaimProblem failure) {
                LoggerFactory.getLogger(Maintenance.class).warn("认领保留期维护失败 code={}", failure.code());
            }
        }
    }
}
