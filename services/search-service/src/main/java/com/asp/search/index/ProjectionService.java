package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 投影读取服务（AsyncAPI output.ingested 薄事件约定）：
 * 按 outputId + outputVersion 从 MySQL 公开投影补齐检索字段，再交投影消费器写索引。
 *
 * <p>版本守卫：out_output.version 与事件不一致即丢弃（旧事件不得回滚索引）；
 * 已删除/非公开成果按 removed 处理，保证检索只含公开数据。
 */
public class ProjectionService {

    private final JdbcTemplate jdbc;
    private final ProjectionConsumer consumer;

    public ProjectionService(JdbcTemplate jdbc, ProjectionConsumer consumer) {
        this.jdbc = jdbc;
        this.consumer = consumer;
    }

    @SuppressWarnings("unchecked")
    public void project(Map<String, Object> envelope) {
        String eventId = String.valueOf(envelope.get("eventId"));
        Map<String, Object> payload = (Map<String, Object>) envelope.get("payload");
        String outputId = String.valueOf(payload.get("outputId"));
        int version = ((Number) payload.get("outputVersion")).intValue();
        String type = String.valueOf(payload.get("type"));
        String change = String.valueOf(payload.get("change"));
        List<String> scholarIds = (List<String>) payload.getOrDefault("scholarIds", List.of());
        List<String> sourceIds = (List<String>) payload.getOrDefault("sourceIds", List.of());

        if ("removed".equals(change)) {
            consume(new OutputIngestedEvent(eventId, outputId, version, type, scholarIds, sourceIds,
                    "removed", null, Set.of(), Set.of(), null, null, null));
            return;
        }

        long numericId = Long.parseLong(outputId.startsWith("out_") ? outputId.substring(4) : outputId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT o.title, o.output_type, o.related_year, o.date_precision, o.version,
                       o.deleted, o.is_public, p.citation_count
                FROM out_output o LEFT JOIN out_paper p ON p.output_id = o.id
                WHERE o.id = ?""", numericId);
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> row = rows.get(0);
        int currentVersion = ((Number) row.get("version")).intValue();
        if (currentVersion != version) {
            // 过期或超前事件：按契约丢弃，由重放/后续事件收敛。
            return;
        }
        boolean deleted = asBool(row.get("deleted"));
        boolean isPublic = asBool(row.get("is_public"));
        if (deleted || !isPublic) {
            consume(new OutputIngestedEvent(eventId, outputId, version, type, scholarIds, sourceIds,
                    "removed", null, Set.of(), Set.of(), null, null, null));
            return;
        }

        Set<String> fieldCodes = new HashSet<>(jdbc.queryForList("""
                SELECT f.code FROM out_output_field of2
                JOIN sch_field f ON f.id = of2.field_id
                WHERE of2.output_id = ?""", String.class, numericId));
        Set<String> institutionIds = new HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT CONCAT('inst_', ai.institution_id)
                FROM out_output_author a
                JOIN out_output_author_institution ai ON ai.author_id = a.id
                WHERE a.output_id = ?""", String.class, numericId));
        Object year = row.get("related_year");
        Object citations = row.get("citation_count");
        consume(new OutputIngestedEvent(eventId, outputId, version,
                String.valueOf(row.get("output_type")), scholarIds, sourceIds, change,
                row.get("title") == null ? null : String.valueOf(row.get("title")),
                fieldCodes, institutionIds,
                year == null ? null : ((Number) year).intValue(),
                row.get("date_precision") == null ? "unknown" : String.valueOf(row.get("date_precision")),
                citations == null ? null : ((Number) citations).intValue()));
    }

    /** MySQL TINYINT(1) 经 JDBC 默认映射为 Boolean，其余数值类型按 Number 处理。 */
    private static boolean asBool(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value instanceof Number n && n.intValue() == 1;
    }

    private void consume(OutputIngestedEvent event) {
        boolean ok = consumer.consume(event);
        if (!ok) {
            throw new IllegalStateException("投影重试耗尽进死信: " + event.eventId());
        }
    }
}