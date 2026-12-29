package com.asp.scholar.infrastructure.search;

import com.asp.scholar.application.ClaimPorts.ClaimProjection;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 有效认领授权是事实源，检索索引的 claim_status 仅作展示；审批通过后即时更新，并定时对账修复失败或历史漂移。 */
public class ElasticsearchScholarClaims implements ClaimProjection {
    private static final Logger LOG = LoggerFactory.getLogger(ElasticsearchScholarClaims.class);
    private static final int PAGE_SIZE = 1000;
    private static final String CLAIMED = "claimed";
    private static final String UNCLAIMED = "unclaimed";

    private final RestClient client;
    private final String dbUrl;
    private final String dbUser;
    private final String dbPassword;

    public ElasticsearchScholarClaims(String endpoint, String esUser, String esPassword,
                                      String dbUrl, String dbUser, String dbPassword) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        var builder = RestClient.builder().baseUrl(endpoint).requestFactory(factory);
        if (!esUser.isBlank()) {
            builder.defaultHeaders(headers -> headers.setBasicAuth(esUser, esPassword));
        }
        this.client = builder.build();
        this.dbUrl = dbUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
    }

    @Override
    public void scholarClaimState(long scholarId, boolean claimed) {
        try {
            client.post().uri("/asp_scholars/_update/{id}?refresh=wait_for", Long.toString(scholarId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("doc", Map.of("claim_status", claimed ? CLAIMED : UNCLAIMED)))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException failure) {
            throw new IllegalStateException("认领状态投影更新失败", failure);
        }
    }

    @Override
    public void reconcile() {
        Set<Long> active = activeGrants();
        Set<Long> indexed = indexedClaimed();
        List<Long> toClaim = active.stream().filter(id -> !indexed.contains(id)).sorted().toList();
        List<Long> toUnclaim = indexed.stream().filter(id -> !active.contains(id)).sorted().toList();
        if (toClaim.isEmpty() && toUnclaim.isEmpty()) {
            return;
        }
        bulkUpdate(toClaim, CLAIMED, toUnclaim, UNCLAIMED);
        LOG.info("认领状态投影对账完成 置为已认领={} 置为未认领={}", toClaim.size(), toUnclaim.size());
    }

    private Set<Long> activeGrants() {
        try (var connection = DriverManager.getConnection(dbUrl, dbUser, dbPassword);
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT scholar_id FROM clm_portal_grant WHERE revoked_at IS NULL")) {
            Set<Long> ids = new LinkedHashSet<>();
            while (rows.next()) {
                ids.add(rows.getLong(1));
            }
            return ids;
        } catch (SQLException failure) {
            throw new IllegalStateException("有效认领授权查询失败", failure);
        }
    }

    private Set<Long> indexedClaimed() {
        Set<Long> ids = new LinkedHashSet<>();
        List<String> after = null;
        while (true) {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("query", Map.of("term", Map.of("claim_status", CLAIMED)));
            request.put("size", PAGE_SIZE);
            request.put("track_total_hits", false);
            request.put("sort", List.of(Map.of("scholar_id", "asc")));
            request.put("_source", List.of("scholar_id"));
            if (after != null) {
                request.put("search_after", after);
            }
            JsonNode response;
            try {
                response = client.post().uri("/asp_scholars/_search?allow_partial_search_results=false")
                        .contentType(MediaType.APPLICATION_JSON).body(request).retrieve().body(JsonNode.class);
            } catch (RestClientException failure) {
                throw new IllegalStateException("认领状态投影查询失败", failure);
            }
            if (response == null || response.path("timed_out").asBoolean()
                    || response.path("_shards").path("failed").asInt() > 0) {
                throw new IllegalStateException("认领状态投影查询未完成");
            }
            JsonNode hits = response.path("hits").path("hits");
            if (!hits.isArray()) {
                throw new IllegalStateException("认领状态投影响应不完整");
            }
            if (hits.isEmpty()) {
                break;
            }
            for (JsonNode hit : hits) {
                try {
                    ids.add(Long.parseLong(hit.path("_source").path("scholar_id").asText()));
                } catch (NumberFormatException ignored) {
                    // 非数值 _id 不会来自当前投影，跳过避免阻塞整批对账。
                }
            }
            if (hits.size() < PAGE_SIZE) {
                break;
            }
            JsonNode sort = hits.get(hits.size() - 1).path("sort");
            if (!sort.isArray() || sort.isEmpty()) {
                break;
            }
            after = new ArrayList<>();
            for (JsonNode value : sort) {
                after.add(value.asText());
            }
        }
        return ids;
    }

    private void bulkUpdate(List<Long> toClaim, String claimState, List<Long> toUnclaim, String unclaimState) {
        StringBuilder lines = new StringBuilder();
        appendUpdates(lines, toClaim, claimState);
        appendUpdates(lines, toUnclaim, unclaimState);
        try {
            JsonNode result = client.post().uri("/asp_scholars/_bulk?refresh=wait_for")
                    .contentType(MediaType.parseMediaType("application/x-ndjson"))
                    .body(lines.toString()).retrieve().body(JsonNode.class);
            if (result != null && result.path("errors").asBoolean()) {
                LOG.warn("认领状态投影批量更新存在失败项");
            }
        } catch (RestClientException failure) {
            throw new IllegalStateException("认领状态投影批量更新失败", failure);
        }
    }

    private static void appendUpdates(StringBuilder lines, List<Long> ids, String state) {
        for (Long id : ids) {
            lines.append("{\"update\":{\"_id\":\"").append(id).append("\"}}\n")
                    .append("{\"doc\":{\"claim_status\":\"").append(state).append("\"}}\n");
        }
    }
}