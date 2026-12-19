package com.asp.stats.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;

/** 由事实供给方离线执行，使用只读一致性副本。HTTP 进程只挂载发布目录。 */
public final class PublishStats {
    private PublishStats() {}

    public static void main(String[] args) throws Exception {
        var env = System.getenv();
        var source = new JdbcStatsFacts(env.get("ASP_DB_URL"), env.get("ASP_DB_USER"),
                env.get("ASP_DB_PASSWORD"), Boolean.parseBoolean(env.get("ASP_STATS_MOCK")));
        var files = new SnapshotFiles(Path.of(env.getOrDefault("ASP_STATS_DIR", "build/stats")),
                new ObjectMapper().findAndRegisterModules()
                        .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS));
        files.publish(source, env.getOrDefault("ASP_STATS_VERSION", "metric-v1"));
        System.out.println("Published " + files.current().id());
    }
}
