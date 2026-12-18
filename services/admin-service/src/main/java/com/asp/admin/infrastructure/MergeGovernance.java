package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 本机部署的 merge 命令，参数只走标准输入，数据库连接由数据面持有。 */
public record MergeGovernance(Path directory, String python, ObjectMapper mapper) implements Writer {
    public Impact inspect(Item item, Change change) {
        return invoke(Map.of("item", item, "change", change)).impact();
    }

    public Applied apply(Item item, Change change, Impact expected, String actor, String preview, String key, String trace) {
        return invoke(Map.of("item", item, "change", change, "expected", expected,
                "actor", actor, "preview", preview, "key", key, "trace", trace));
    }

    private Applied invoke(Map<String, Object> command) {
        try {
            Process process = new ProcessBuilder(python, "-X", "utf8", "-m", "etl.merge.governance")
                    .directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                try (var input = process.getOutputStream()) {
                    mapper.writeValue(input, command);
                }
                if (!process.waitFor(45, TimeUnit.SECONDS)) throw new AdminProblem(50301, "治理事务超时");
                if (process.exitValue() == 9) throw new AdminProblem(40901, "治理依据或影响已变化，请重新预览");
                if (process.exitValue() != 0) throw new AdminProblem(50301, "治理事实入口不可用");
                return mapper.readValue(process.getInputStream(), Applied.class);
            } finally {
                process.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AdminProblem(50301, "治理调用中断");
        } catch (IOException unavailable) {
            throw new AdminProblem(50301, "治理事实入口不可用");
        }
    }
}
