package com.asp.stats.infrastructure;

import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.StatsUnavailable;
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

/** 分析快照按 ID 只写一次；校验和验证原始字节，重启后仍可固定原范围。 */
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
    public synchronized Snapshot save(Snapshot snapshot) {
        String id = snapshot.meta().snapshotId();
        var existing = find(id);
        if (existing.isPresent()) {
            return existing.get();
        }
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            byte[] payload = json.writeValueAsBytes(snapshot);
            var envelope = new Envelope(checksum(payload), Base64.getEncoder().encodeToString(payload));
            temporary = Files.createTempFile(directory, "snapshot-", ".tmp");
            json.writeValue(temporary.toFile(), envelope);
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, directory.resolve(id + ".json"), StandardCopyOption.ATOMIC_MOVE);
            return snapshot;
        } catch (IOException failure) {
            throw new StatsUnavailable("分析快照保存失败", failure);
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
    public Optional<Snapshot> find(String snapshotId) {
        // 标识由本服务生成，校验格式同时阻止把 query 参数解析成目录路径。
        if (!snapshotId.matches("snap-[a-f0-9]{56}")) {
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
                throw new IOException("快照校验和不匹配");
            }
            var snapshot = json.readValue(payload, Snapshot.class);
            if (!snapshotId.equals(snapshot.meta().snapshotId())) {
                throw new IOException("快照标识不匹配");
            }
            return Optional.of(snapshot);
        } catch (IOException | IllegalArgumentException failure) {
            throw new StatsUnavailable("分析快照读取失败", failure);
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
