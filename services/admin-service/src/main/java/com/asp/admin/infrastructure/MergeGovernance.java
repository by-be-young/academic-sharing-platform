package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.application.AdminState.SavedPreview;
import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 通过同机标准输入调用 merge。业务参数不进入进程命令行。 */
public final class MergeGovernance implements Writer {
    private final String python;
    private final Path directory;
    private final ObjectMapper json;

    private final Path fixture;

    public MergeGovernance(String python, Path directory, ObjectMapper json) {
        this(python, directory, json, null);
    }

    public MergeGovernance(String python, Path directory, ObjectMapper json, Path fixture) {
        this.fixture = fixture;
        this.python = python;
        this.directory = directory;
        this.json = json;
    }

    public Impact inspect(Item item, Change change) {
        return invoke(Map.of("mode", "inspect", "item", item, "change", change)).impact();
    }

    public Receipt apply(Item item, SavedPreview saved, String key, String trace) {
        return invoke(Map.of("mode", "apply", "item", item, "change", saved.change(),
                "actor", saved.actorId(), "trace", trace, "key", key, "previewId", saved.value().previewId(),
                "expected", saved.expected()));
    }

    private Receipt invoke(Map<String, Object> command) {
        var builder = new ProcessBuilder(python, "-X", "utf8", "-m", "etl.merge.governance")
                .directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(k -> k.startsWith("ASP_")
                && !k.startsWith("ASP_ETL_MYSQL_"));
        if (fixture != null) builder.environment().put("ASP_GOV_FIXTURE_DB", fixture.toAbsolutePath().toString());
        try {
            Process process = builder.start();
            try {
                try (var input = process.getOutputStream()) { json.writeValue(input, command); }
                var response = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try (var stream = process.getInputStream()) { return stream.readAllBytes(); }
                    catch (IOException e) { throw new java.io.UncheckedIOException(e); }
                });
                if (!process.waitFor(45, TimeUnit.SECONDS) || process.exitValue() != 0) throw new IOException();
                var node = json.readTree(response.get(5, TimeUnit.SECONDS));
                if (node.path("code").asInt() == 40901) throw new AdminProblem(40901, "治理依据或版本已变化");
                if (!node.hasNonNull("impact") || ("apply".equals(command.get("mode"))
                        && !node.path("difference").isIntegralNumber())) throw new IOException();
                return json.treeToValue(node, Receipt.class);
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AdminProblem(50301, "治理命令中断");
        } catch (IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new AdminProblem(50301, "治理服务不可用");
        }
    }
}
