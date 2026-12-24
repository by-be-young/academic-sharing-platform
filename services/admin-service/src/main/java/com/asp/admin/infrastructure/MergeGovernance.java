package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 通过标准输入调用 merge 治理命令；回执落到临时文件并限制大小，业务参数不进入命令行。 */
public final class MergeGovernance implements Writer {
    /** 单次治理回执上限，超限回执拒绝解析，避免异常子进程结果耗尽内存。 */
    private static final long MAX_RESPONSE_BYTES = 4L * 1024 * 1024;
    private final String python;
    private final Path directory;
    private final ObjectMapper json;
    private final Path fixture;

    public MergeGovernance(String python, Path directory, ObjectMapper json) {
        this(python, directory, json, null);
    }

    public MergeGovernance(Path directory, String python, ObjectMapper json) {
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

    public Applied apply(Item item, Change change, Impact expected, String actor, String preview, String key, String trace) {
        return invoke(Map.of("mode", "apply", "item", item, "change", change, "expected", expected,
                "actor", actor, "trace", trace, "key", key, "previewId", preview));
    }

    private Applied invoke(Map<String, Object> command) {
        Path output = null;
        var builder = new ProcessBuilder(python, "-X", "utf8", "-m", "etl.merge.governance")
                .directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(k -> k.startsWith("ASP_")
                && !k.startsWith("ASP_ETL_MYSQL_"));
        if (fixture != null) builder.environment().put("ASP_GOV_FIXTURE_DB", fixture.toAbsolutePath().toString());
        try {
            output = Files.createTempFile("asp-governance-", ".json");
            Process process = builder.redirectOutput(output.toFile()).start();
            try {
                try (var input = process.getOutputStream()) {
                    json.writeValue(input, command);
                }
                if (!process.waitFor(45, TimeUnit.SECONDS)) throw new AdminProblem(50301, "治理事务超时");
                if (process.exitValue() == 9) throw new AdminProblem(40901, "治理依据或影响已变化，请重新预览");
                if (process.exitValue() != 0) throw new AdminProblem(50301, "治理事实入口不可用");
                if (Files.size(output) > MAX_RESPONSE_BYTES) throw new AdminProblem(50301, "治理回执超出大小限制");
                var node = json.readTree(output.toFile());
                if (node.path("code").asInt() == 40901) throw new AdminProblem(40901, "治理依据或版本已变化");
                if (!node.hasNonNull("impact") || ("apply".equals(command.get("mode"))
                        && !node.path("difference").isIntegralNumber())) {
                    throw new IOException("治理回执缺少影响快照或差异校验");
                }
                return new Applied(node.path("auditId").asText(null),
                        json.treeToValue(node.get("impact"), Impact.class));
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AdminProblem(50301, "治理命令中断");
        } catch (IOException | IllegalArgumentException unavailable) {
            throw new AdminProblem(50301, "治理服务不可用");
        } finally {
            if (output != null) {
                try {
                    Files.deleteIfExists(output);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响已经提交的治理事务结果。
                }
            }
        }
    }
}