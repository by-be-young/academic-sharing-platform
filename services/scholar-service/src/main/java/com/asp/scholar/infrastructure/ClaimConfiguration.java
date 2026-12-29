package com.asp.scholar.infrastructure;

import com.asp.scholar.application.AppealService;
import com.asp.scholar.application.ClaimPorts.ClaimProjection;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ClaimService;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.infrastructure.persistence.JdbcClaimDatabase;
import com.asp.scholar.infrastructure.search.ElasticsearchScholarClaims;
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
    JdbcClaimDatabase claimDatabase(ObjectMapper json, @Value("${asp.mysql.url}") String url,
                                    @Value("${asp.mysql.user}") String user,
                                    @Value("${asp.mysql.password}") String password,
                                    @Value("${asp.claim.private-key}") String key) {
        return new JdbcClaimDatabase(url, user, password, json, new PrivateCipher(key));
    }

    @Bean
    Clock claimClock() {
        return Clock.systemUTC();
    }

    @Bean
    ClaimProjection claimProjection(
            @Value("${ASP_ES_ENDPOINT:http://127.0.0.1:9200}") String endpoint,
            @Value("${ASP_ES_USER:}") String esUser,
            @Value("${ASP_ES_PASSWORD:}") String esPassword,
            @Value("${asp.mysql.url}") String url,
            @Value("${asp.mysql.user}") String user,
            @Value("${asp.mysql.password}") String password) {
        return new ElasticsearchScholarClaims(endpoint, esUser, esPassword, url, user, password);
    }

    @Bean
    ClaimService claimService(JdbcClaimDatabase db, ObjectMapper json, Clock claimClock,
                              @Value("${asp.claim.private-key}") String key,
                              @Value("${asp.claim.private-dir}") Path root,
                              ClaimProjection projection) {
        var cipher = new PrivateCipher(key);
        return new ClaimService(db, new PrivateFileStore(root, cipher), json, claimClock, projection);
    }

    @Bean
    AppealService appealService(JdbcClaimDatabase db, ObjectMapper json, Clock claimClock,
                                ClaimProjection projection) {
        return new AppealService(db, json, claimClock, projection);
    }

    @Bean
    Maintenance claimMaintenance(ClaimService service, ClaimProjection projection) {
        return new Maintenance(service, projection);
    }

    record Maintenance(ClaimService service, ClaimProjection projection) {
        @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
        void expireAndPrune() {
            try {
                service.expireDueClaims();
                service.prunePrivateData();
            } catch (ClaimProblem failure) {
                LoggerFactory.getLogger(Maintenance.class).warn("认领保留期维护失败 code={}", failure.code());
            }
        }

        /** 兜底修复投影失败、历史认领或授权撤销留下的 claim_status 漂移。 */
        @Scheduled(initialDelayString = "${asp.claim.projection-initial-ms:15000}",
                fixedDelayString = "${asp.claim.projection-sync-ms:10000}")
        void syncClaimProjection() {
            try {
                projection.reconcile();
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(Maintenance.class).warn("学者认领状态投影对账失败");
            }
        }
    }
}
