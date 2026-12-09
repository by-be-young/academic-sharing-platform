package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import com.asp.search.model.OutputDoc;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Elasticsearch 索引适配器（C1-10 GAP-03 最小闭环）：与 {@link OutputIndex} 同 API，
 * 查询引擎与投影消费器无需改动即可切换到真实 ES。
 *
 * <p>写入走物理索引（禁止直写读别名），版本守卫用 ES external_gte；
 * eventId 幂等记 evt_consumed（consumer_code='search-indexer'）；
 * 字段对齐 docs/05-构件设计/database/es/mappings/asp_outputs.template.json（dynamic=strict）。
 */
public class EsOutputIndex extends OutputIndex {

    private static final String CONSUMER_CODE = "search-indexer";
    private static final int SNAPSHOT_SIZE = 10000;

    private final String endpoint;
    private final String physicalIndex;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final HttpClient http;

    public EsOutputIndex(String endpoint, IndexAliasRegistry registry, JdbcTemplate jdbc, ObjectMapper json) {
        this.endpoint = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        this.physicalIndex = registry.resolveForQuery();
        this.jdbc = jdbc;
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        ensureInfrastructure();
    }

    private void ensureInfrastructure() {
        try {
            String template;
            try (InputStream in = EsOutputIndex.class.getResourceAsStream("/es/asp_outputs.template.json")) {
                if (in == null) {
                    throw new IllegalStateException("缺少 ES 模板资源 /es/asp_outputs.template.json");
                }
                template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            send("PUT", "/_index_template/asp_outputs", template);
            HttpResponse<String> exists = send("GET", "/" + physicalIndex, null);
            if (exists.statusCode() == 404) {
                // 单节点验收环境副本置 0，其余设置/映射/别名由模板提供。
                send("PUT", "/" + physicalIndex, "{\"settings\":{\"number_of_replicas\":0}}");
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("ES 索引基础设施初始化失败", e);
        }
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        builder.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Override
    public ApplyResult apply(OutputIngestedEvent event) {
        if (event == null) {
            return ApplyResult.IGNORED_STALE;
        }
        Integer dup = jdbc.queryForObject(
                "SELECT COUNT(*) FROM evt_consumed WHERE consumer_code = ? AND event_id = ?",
                Integer.class, CONSUMER_CODE, event.eventId());
        if (dup != null && dup > 0) {
            return ApplyResult.IGNORED_DUPLICATE;
        }
        try {
            ApplyResult result;
            if ("removed".equals(event.change())) {
                HttpResponse<String> resp = send("DELETE", "/" + physicalIndex + "/_doc/" + event.outputId(), null);
                if (resp.statusCode() >= 300 && resp.statusCode() != 404) {
                    throw new IllegalStateException("ES 删除失败: " + resp.statusCode() + " " + resp.body());
                }
                result = ApplyResult.APPLIED;
            } else {
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("output_id", event.outputId());
                doc.put("output_type", event.type());
                doc.put("title", event.title());
                doc.put("publish_year", event.publishYear());
                doc.put("date_precision", event.datePrecision());
                doc.put("citation_count", event.citationCount());
                doc.put("field_codes", new ArrayList<>(event.fieldCodes()));
                doc.put("institution_ids", new ArrayList<>(event.institutionIds()));
                doc.put("source_ids", event.sourceIds());
                doc.put("is_deleted", false);
                doc.put("updated_at", Instant.now().toString());
                HttpResponse<String> resp = send("PUT",
                        "/" + physicalIndex + "/_doc/" + event.outputId()
                                + "?version_type=external_gte&version=" + event.outputVersion(),
                        json.writeValueAsString(doc));
                if (resp.statusCode() == 409) {
                    return ApplyResult.IGNORED_STALE;
                }
                if (resp.statusCode() >= 300) {
                    throw new IllegalStateException("ES 写入失败: " + resp.statusCode() + " " + resp.body());
                }
                result = ApplyResult.APPLIED;
            }
            jdbc.update("""
                    INSERT IGNORE INTO evt_consumed (consumer_code, event_id, aggregate_version, completed_at)
                    VALUES (?, ?, ?, NOW(6))""",
                    CONSUMER_CODE, event.eventId(), event.outputVersion());
            return result;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("ES 投影写入异常: " + event.eventId(), e);
        }
    }

    @Override
    public List<OutputDoc> snapshot() {
        try {
            HttpResponse<String> resp = send("POST", "/" + physicalIndex + "/_search",
                    "{\"size\":" + SNAPSHOT_SIZE + ",\"version\":true,\"query\":{\"match_all\":{}}}");
            if (resp.statusCode() == 404) {
                return List.of();
            }
            if (resp.statusCode() >= 300) {
                throw new IllegalStateException("ES 快照查询失败: " + resp.statusCode());
            }
            JsonNode hits = json.readTree(resp.body()).path("hits").path("hits");
            List<OutputDoc> docs = new ArrayList<>();
            for (JsonNode hit : hits) {
                docs.add(toDoc(hit.path("_source"), hit.path("_version").asLong(1)));
            }
            return docs;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("ES 快照读取异常", e);
        }
    }

    @Override
    public OutputDoc get(String outputId) {
        try {
            HttpResponse<String> resp = send("GET", "/" + physicalIndex + "/_doc/" + outputId, null);
            if (resp.statusCode() == 404) {
                return null;
            }
            JsonNode node = json.readTree(resp.body());
            if (!node.path("found").asBoolean(false)) {
                return null;
            }
            return toDoc(node.path("_source"), node.path("_version").asLong(1));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("ES 文档读取异常: " + outputId, e);
        }
    }

    @Override
    public int size() {
        try {
            HttpResponse<String> resp = send("GET", "/" + physicalIndex + "/_count", null);
            if (resp.statusCode() == 404) {
                return 0;
            }
            return json.readTree(resp.body()).path("count").asInt(0);
        } catch (Exception e) {
            throw new IllegalStateException("ES 计数异常", e);
        }
    }

    private OutputDoc toDoc(JsonNode source, long version) {
        Set<String> fields = new HashSet<>();
        source.path("field_codes").forEach(n -> fields.add(n.asText()));
        Set<String> institutions = new HashSet<>();
        source.path("institution_ids").forEach(n -> institutions.add(n.asText()));
        JsonNode year = source.path("publish_year");
        JsonNode citations = source.path("citation_count");
        int citationValue = citations.asInt(-1);
        return new OutputDoc(
                source.path("output_id").asText(),
                source.path("output_type").asText(),
                source.path("title").asText(""),
                fields,
                institutions,
                year.isMissingNode() || year.isNull() ? null : year.asInt(),
                source.path("date_precision").asText("unknown"),
                citationValue < 0 ? null : citationValue,
                List.of(),
                version);
    }
}