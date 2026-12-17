package com.asp.stats.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.stats.domain.ScholarGraph;
import com.asp.stats.domain.StatsUnavailable;
import java.sql.DriverManager;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 在 SQL 读取边界验证有效主成果与多署名机构，避免仅测人工构造的图。 */
class JdbcStatsFactsTest {
    @Test
    void deletedAndMergedOutputsNeverBecomeCooperationEdges() throws Exception {
        String url = "jdbc:h2:mem:stats-facts;MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (var db = DriverManager.getConnection(url, "sa", ""); var sql = db.createStatement()) {
            sql.execute("CREATE TABLE out_output(id BIGINT, output_type VARCHAR, related_year INT, is_simulated BOOLEAN, updated_at TIMESTAMP, deleted INT, merged_into BIGINT)");
            sql.execute("CREATE TABLE out_output_field(output_id BIGINT, field_id BIGINT)");
            sql.execute("CREATE TABLE out_output_author(id BIGINT, output_id BIGINT, scholar_id BIGINT)");
            sql.execute("CREATE TABLE out_output_author_institution(author_id BIGINT, institution_id BIGINT)");
            sql.execute("CREATE TABLE sch_scholar(id BIGINT, display_name VARCHAR)");
            sql.execute("CREATE TABLE sch_institution(id BIGINT, name VARCHAR)");
            sql.execute("CREATE TABLE sch_field(id BIGINT, code VARCHAR)");
            sql.execute("CREATE TABLE clm_portal_grant(scholar_id BIGINT, revoked_at TIMESTAMP)");
            sql.execute("CREATE TABLE sta_metric_daily(id BIGINT)");
            sql.execute("INSERT INTO out_output VALUES (1,'paper',2020,false,TIMESTAMP '2026-12-17 00:00:00',0,NULL),(2,'patent',2021,false,TIMESTAMP '2026-12-17 00:00:00',0,NULL),(3,'paper',2022,false,TIMESTAMP '2026-12-17 00:00:00',1,NULL),(4,'paper',2023,false,TIMESTAMP '2026-12-17 00:00:00',0,1)");
            sql.execute("INSERT INTO sch_scholar VALUES(1,'A'),(2,'B')");
            sql.execute("INSERT INTO sch_institution VALUES(10,'I'),(11,'J')");
            sql.execute("INSERT INTO sch_field VALUES(1,'AI')");
            for (int id = 1; id <= 4; id++) {
                sql.execute("INSERT INTO out_output_field VALUES(" + id + ",1)");
                sql.execute("INSERT INTO out_output_author VALUES(" + (id * 2) + "," + id + ",1),(" + (id * 2 + 1) + "," + id + ",2)");
            }
            sql.execute("INSERT INTO out_output_author_institution VALUES(2,10),(2,11),(3,10)");
        }
        var facts = new JdbcStatsFacts(url, "sa", "").load();
        assertEquals(2, facts.outputs().size());
        assertEquals(Set.of(10L, 11L), facts.outputs().getFirst().authorships().getFirst().institutionIds());
        var graph = ScholarGraph.fromOutputs(facts.outputs().stream()
                .map(output -> new ScholarGraph.Output(output.id(), output.authorships())).toList());
        assertEquals(2, graph.edges().getFirst().sharedOutputCount());
        assertTrue(facts.publishedSnapshot());
    }

    @Test
    void missingFactsSchemaIsUnavailable() {
        assertThrows(StatsUnavailable.class, () -> new JdbcStatsFacts("jdbc:h2:mem:missing-stats", "sa", "").load());
    }
}
