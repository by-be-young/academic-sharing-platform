package com.asp.output.infrastructure.references;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.output.domain.OutputRead.Unavailable;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 验证来源许可状态随公开参考快照读取，旧格式不会被误算成零个已准入源。 */
class PublishedReferencesTest {
    @TempDir Path directory;

    @Test
    void loadsApprovedSourcesForCompletenessCounts() throws Exception {
        var file = directory.resolve("references.json");
        Files.writeString(file, """
                {"schemaVersion":1,"dataAsOf":"2026-12-17T00:00:00Z","references":{
                  "scholars":{},"institutions":{},"fields":{},"sourceLicenses":{},
                  "approvedSources":{"7":true,"8":false}}}
                """);

        var references = new PublishedReferences(file.toString(), new ObjectMapper()).load();

        assertEquals(true, references.approvedSources().get("7"));
        assertEquals(false, references.approvedSources().get("8"));
    }

    @Test
    void rejectsSnapshotWithoutApprovalStatus() throws Exception {
        var file = directory.resolve("old-references.json");
        Files.writeString(file, """
                {"schemaVersion":1,"dataAsOf":"2026-12-17T00:00:00Z","references":{
                  "scholars":{},"institutions":{},"fields":{},"sourceLicenses":{}}}
                """);

        assertThrows(Unavailable.class,
                () -> new PublishedReferences(file.toString(), new ObjectMapper()).load());
    }

    @Test
    void cachesSnapshotAndReloadsWhenFileChanges() throws Exception {
        var file = directory.resolve("cache-references.json");
        Files.writeString(file, """
                {"schemaVersion":1,"dataAsOf":"2026-12-17T00:00:00Z","references":{
                  "scholars":{},"institutions":{},"fields":{},"sourceLicenses":{},
                  "approvedSources":{"7":true}}}
                """);
        var reader = new PublishedReferences(file.toString(), new ObjectMapper());

        var first = reader.load();
        assertSame(first, reader.load());
        assertEquals(true, first.approvedSources().get("7"));

        Files.writeString(file, """
                {"schemaVersion":1,"dataAsOf":"2026-12-17T00:01:00Z","references":{
                  "scholars":{},"institutions":{},"fields":{},"sourceLicenses":{},
                  "approvedSources":{"7":false}}}
                """);
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(
                Files.getLastModifiedTime(file).toMillis() + 2000));
        assertEquals(false, reader.load().approvedSources().get("7"));
    }
}
