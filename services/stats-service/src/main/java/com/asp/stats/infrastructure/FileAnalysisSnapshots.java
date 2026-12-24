package com.asp.stats.infrastructure;

import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.StatsUnavailable;
import com.asp.stats.domain.StatsView;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 分析范围元信息按发布快照标识只写一次；事实仍从不可变发布卷读取。 */
@Repository
public final class FileAnalysisSnapshots implements AnalysisSnapshots {
    private final Path directory;
    private final ObjectMapper json;

    public FileAnalysisSnapshots(@Value("${asp.stats.analysis-snapshot-dir}") String directory,
                                  ObjectMapper json) {
        this.directory = Path.of(directory);
        this.json = json;
    }

    @Override
    public synchronized void save(StatsView.Meta meta) {
        String id = meta.snapshotId();
        if (find(id).isPresent()) {
            return;
        }
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            byte[] payload = json.writeValueAsBytes(meta);
            var envelope = new Envelope(checksum(payload), Base64.getEncoder().encodeToString(payload));
            temporary = Files.createTempFile(directory, "analysis-", ".tmp");
            json.writeValue(temporary.toFile(), envelope);
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, directory.resolve(id + ".json"), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            throw new StatsUnavailable("分析快照元信息保存失败", failure);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException failure) {
                    // 临时文件不参与读取；保留原始写入错误供 application 层映射。
                }
            }
        }
    }

    @Override
    public Optional<StatsView.Meta> find(String snapshotId) {
        // 标识由发布卷键与范围摘要组成，校验格式同时阻止路径穿越。
        if (snapshotId == null || !snapshotId.matches("[A-Za-z0-9_-]{64}")) {
            return Optional.empty();
        }
        Path file = directory.resolve(snapshotId + ".json");
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            var envelope = json.readValue(file.toFile(), Envelope.class);
            byte[] payload = Base64.getDecoder().decode(envelope.payload());
            if (!checksum(payload).equals(envelope.sha256())) {
                throw new IOException("快照元信息校验和不匹配");
            }
            var meta = json.readValue(payload, StatsView.Meta.class);
            if (!snapshotId.equals(meta.snapshotId())) {
                throw new IOException("快照标识不匹配");
            }
            return Optional.of(meta);
        } catch (IOException | IllegalArgumentException failure) {
            throw new StatsUnavailable("分析快照元信息读取失败", failure);
        }
    }

    private static String checksum(byte[] payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("JDK 缺少 SHA-256", failure);
        }
    }

    private record Envelope(String sha256, String payload) {}
}