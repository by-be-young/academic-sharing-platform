package com.asp.stats.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.stats.application.StatsService;
import com.asp.stats.domain.StatsView.Scope;
import com.asp.stats.domain.StatsUnavailable;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnapshotFilesTest {
    @TempDir Path dir;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Test
    void readOnlyProjectionRefreshAndRestart() throws Exception {
        String url = "jdbc:h2:mem:stats;MODE=MySQL";
        try (var db = DriverManager.getConnection(url, "sa", ""); var sql = db.createStatement()) {
            sql.execute("""
                    CREATE TABLE out_output(id bigint, output_type varchar, related_year int,
                        is_simulated boolean, updated_at timestamp, deleted int, merged_into bigint, is_public int default 1);
                    INSERT INTO out_output(id,output_type,related_year,is_simulated,updated_at,deleted,merged_into) VALUES
                      (1,'paper',2020,false,CURRENT_TIMESTAMP,0,null),
                      (2,'paper',2020,false,CURRENT_TIMESTAMP,0,1),
                      (3,'paper',2021,false,CURRENT_TIMESTAMP,1,null),
                      (4,'award',null,true,CURRENT_TIMESTAMP,0,null);
                    CREATE TABLE out_output_field(output_id bigint,field_id bigint);
                    INSERT INTO out_output_field VALUES(1,1);
                    CREATE TABLE out_output_author(id bigint, output_id bigint, scholar_id bigint);
                    INSERT INTO out_output_author VALUES(1,1,1);
                    CREATE TABLE sch_scholar(id bigint, display_name varchar);
                    INSERT INTO sch_scholar VALUES(1,'S');
                    CREATE TABLE out_output_author_institution(author_id bigint,institution_id bigint);
                    INSERT INTO out_output_author_institution VALUES(1,10),(1,11);
                    CREATE TABLE sch_institution(id bigint,name varchar);
                    INSERT INTO sch_institution VALUES(10,'I'),(11,'J');
                    CREATE TABLE sch_field(id bigint,code varchar);
                    INSERT INTO sch_field VALUES(1,'AI');
                    CREATE TABLE clm_portal_grant(scholar_id bigint, revoked_at timestamp);
                    INSERT INTO clm_portal_grant VALUES(1,null);
                    """);
            var source = new JdbcStatsFacts(url, "sa", "", false);
            var files = new SnapshotFiles(dir, json);
            var stats = new StatsService(files);
            var scope = new Scope(null, null, "AI", null);
            assertEquals("not_generated", stats.overview(scope).state());
            files.publish(() -> {
                assertEquals("refreshing", stats.overview(scope).state());
                return source.load();
            }, "v1");
            var first = stats.overview(scope).snapshot();
            assertEquals(1, first.result().effectiveOutputs());
            assertEquals(2, first.result().institutions());
            assertEquals(2, stats.rankings(scope, null, 1, 20, null).snapshot().total());
            sql.execute("DELETE FROM clm_portal_grant");
            assertEquals(1, stats.rankings(scope, null, 1, 20, null).snapshot().result().getFirst().claimedOutputCount());
            assertThrows(StatsUnavailable.class, () -> files.publish(() -> {
                throw new StatsUnavailable("offline", null);
            }, "v1"));
            assertEquals("refresh_failed", stats.overview(scope).state());
            assertEquals(first, stats.overview(scope).snapshot());
            files.publish(source, "v2");
            assertNotEquals(first.meta().snapshotId(), stats.overview(scope).snapshot().meta().snapshotId());
            Files.writeString(dir.resolve(files.current().id() + ".json"), "broken");
            var restored = new StatsService(new SnapshotFiles(dir, json)).overview(scope);
            assertEquals("refresh_failed", restored.state());
            assertEquals(first, restored.snapshot());
        }
    }
}
