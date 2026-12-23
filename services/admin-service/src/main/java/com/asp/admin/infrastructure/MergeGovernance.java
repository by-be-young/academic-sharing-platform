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

/** 本机部署的 merge 命令，参数只走标准输入，数据库连接由数据面持有。 */
public record MergeGovernance(Path directory, String python, ObjectMapper mapper) implements Writer {
    /** 单次治理回执上限，超限回执拒绝解析，避免异常子进程结果耗尽内存。 */
    private static final long MAX_RESPONSE_BYTES = 4L * 1024 * 1024;

    public Impact inspect(Item item, Change change) {
        return invoke(Map.of("item", item, "change", change)).impact();
    }

    public Applied apply(Item item, Change change, Impact expected, String actor, String preview, String key, String trace) {
        return invoke(Map.of("item", item, "change", change, "expected", expected,
                "actor", actor, "preview", preview, "key", key, "trace", trace));
    }

    private Applied invoke(Map<String, Object> command) {
        Path output = null;
        try {
            // 输出重定向到临时文件，避免回执超过管道缓冲区时子进程写阻塞到超时。
            output = Files.createTempFile("asp-governance-", ".json");
            Process process = new ProcessBuilder(python, "-X", "utf8", "-m", "etl.merge.governance")
                    .directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(output.toFile()).start();
            try {
                try (var input = process.getOutputStream()) {
                    mapper.writeValue(input, command);
                }
                if (!process.waitFor(45, TimeUnit.SECONDS)) throw new AdminProblem(50301, "治理事务超时");
                if (process.exitValue() == 9) throw new AdminProblem(40901, "治理依据或影响已变化，请重新预览");
                if (process.exitValue() != 0) throw new AdminProblem(50301, "治理事实入口不可用");
                if (Files.size(output) > MAX_RESPONSE_BYTES) throw new AdminProblem(50301, "治理回执超出大小限制");
                return mapper.readValue(output.toFile(), Applied.class);
            } finally {
                process.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AdminProblem(50301, "治理调用中断");
        } catch (IOException unavailable) {
            throw new AdminProblem(50301, "治理事实入口不可用");
        } finally {
            if (output != null) {
                try {
                    Files.deleteIfExists(output);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响已完成的治理事务结果。
                }
            }
        }
    }
}
