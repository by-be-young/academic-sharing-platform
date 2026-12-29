package com.asp.stats.infrastructure;

import com.asp.stats.domain.ForecastAudit;
import com.asp.stats.domain.StatsUnavailable;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 每个快照/方法/范围保存一份 JSON 评估记录；临时文件写完后原子替换。 */
@Repository
public final class FileForecastAudit implements ForecastAudit {
    private final Path directory;
    private final ObjectMapper json;

    public FileForecastAudit(@Value("${asp.stats.forecast-audit-dir}") String directory,
                             ObjectMapper json) {
        this.directory = Path.of(directory);
        this.json = json;
    }

    @Override
    public void save(Run run) {
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            byte[] key = json.writeValueAsBytes(new Object[]{run.snapshotId(), run.methodVersion(), run.scope(),
                    run.evaluatedAt().atZone(java.time.ZoneOffset.UTC).getYear()});
            String name = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key));
            temporary = Files.createTempFile(directory, "evaluation-", ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), run);
            Files.move(temporary, directory.resolve(name + ".json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new StatsUnavailable("预测评估记录保存失败", failure);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException failure) {
                    // 主写入异常保留为调用方可见错误；临时文件可由运维按目录策略清理。
                }
            }
        }
    }
}
