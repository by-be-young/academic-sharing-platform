package com.asp.search.infrastructure.search;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 相关性打分配置校验与静态检查：权重、τ、maxCitation 只能来自配置，不在打分代码里写死。 */
class RankingConfigTest {
    private static final Path MAIN_SOURCES = Path.of("src/main/java/com/asp/search/infrastructure/search");
    private static final Path APPLICATION = Path.of("src/main/resources/application.yml");

    @Test
    void rejectsInvalidRankingValues() {
        assertThrows(IllegalArgumentException.class, () -> new RankingConfig(-1, 0.3, 0.1, 180, 10000, "v1"));
        assertThrows(IllegalArgumentException.class, () -> new RankingConfig(0.6, 0.3, 0.1, 0, 10000, "v1"));
        assertThrows(IllegalArgumentException.class, () -> new RankingConfig(0.6, 0.3, 0.1, 180, -1, "v1"));
        assertThrows(IllegalArgumentException.class, () -> new RankingConfig(0.6, 0.3, 0.1, 180, 10000, " "));
        assertThrows(IllegalArgumentException.class, () -> new RankingConfig(Double.NaN, 0.3, 0.1, 180, 10000, "v1"));
        assertEquals(Math.log1p(0), new RankingConfig(1, 1, 1, 1, 0, "v0").logMaxCitation());
    }

    /** 三道防线之一静态检查：打分代码中不得出现 0.6/0.3/0.1/180 等初始权重魔法数。 */
    @Test
    void rankingWeightsAreNotHardcodedInScoringSources() throws IOException {
        var forbidden = Pattern.compile("(?<![0-9.])(0\\.6|0\\.3|0\\.1|180)(?![0-9])");
        for (var name : List.of("ElasticsearchOutputIndex.java", "RankingConfig.java")) {
            var source = Files.readString(MAIN_SOURCES.resolve(name));
            assertFalse(forbidden.matcher(source).find(), name + " 中出现硬编码权重或 τ");
        }
    }

    /** 配置入口：application.yml 的 asp.search.rank 段包含权重、τ、maxCitation 与 version。 */
    @Test
    void rankingSectionIsPresentInApplicationConfig() throws IOException {
        var yml = Files.readString(APPLICATION);
        var rankIndex = yml.indexOf("\n    rank:");
        assertTrue(rankIndex >= 0, "缺少 asp.search.rank 配置段");
        var rankSection = yml.substring(rankIndex);
        assertTrue(rankSection.contains("version:"));
        assertTrue(rankSection.contains("w1:"));
        assertTrue(rankSection.contains("w2:"));
        assertTrue(rankSection.contains("w3:"));
        assertTrue(rankSection.contains("tau-days:"));
        assertTrue(rankSection.contains("max-citation:"));
    }
}