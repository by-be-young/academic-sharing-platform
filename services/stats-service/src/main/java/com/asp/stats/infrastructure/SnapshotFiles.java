package com.asp.stats.infrastructure;

import com.asp.stats.domain.Publication;
import com.asp.stats.domain.StatsFactStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 单写者原子发布，读取进程只需快照卷的读权限。 */
@Component
public class SnapshotFiles implements Publication.Reader {
    private record Manifest(String state, String current, String previous) {}
    private final Path dir;
    private final ObjectMapper json;
    private Publication cached;

    public SnapshotFiles(@Value("${asp.stats.directory}") Path dir, ObjectMapper json) {
        this.dir = dir;
        this.json = json;
    }

    private Manifest manifest() throws IOException {
        Path path = dir.resolve("current.json");
        return Files.notExists(path) ? new Manifest("not_generated", null, null)
                : json.readValue(path.toFile(), Manifest.class);
    }

    @Override
    public synchronized Publication current() {
        try {
            Manifest index = manifest();
            if (index.current() == null) {
                return new Publication(index.state(), null, null, null, null);
            }
            if (cached == null || !index.current().equals(cached.id())) {
                try {
                    cached = read(index.current());
                } catch (IOException damaged) {
                    if (index.previous() != null) {
                        cached = read(index.previous());
                    }
                    throw damaged;
                }
            }
            return cached.withState(index.state());
        } catch (IOException failure) {
            return cached == null ? new Publication("refresh_failed", null, null, null, null)
                    : cached.withState("refresh_failed");
        }
    }

    private Publication read(String id) throws IOException {
        if (!id.matches("[a-f0-9]{64}")) {
            throw new IOException("无效快照引用");
        }
        byte[] bytes = Files.readAllBytes(dir.resolve(id + ".json"));
        if (!digest(bytes).equals(id)) {
            throw new IOException("统计快照校验失败");
        }
        var value = json.readValue(bytes, Publication.class);
        return new Publication("ready", id, value.version(), value.generatedAt(), value.data());
    }

    /** 全量替换，发布前校验落盘内容，失败保留原生成时间和口径。 */
    public void publish(StatsFactStore source, String version) throws IOException {
        Files.createDirectories(dir);
        String previous = current().id();
        var index = manifest();
        mark("refreshing", previous, index.previous());
        try {
            var facts = source.load();
            if (!facts.publishedSnapshot() || version.isBlank()) {
                throw new IOException("事实投影或口径版本缺失");
            }
            var publication = new Publication("ready", null, version, Instant.now(), facts);
            byte[] bytes = json.writeValueAsBytes(publication);
            String id = digest(bytes);
            save(id + ".json", bytes);
            read(id);
            mark("ready", id, previous);
        } catch (IOException | RuntimeException error) {
            mark("refresh_failed", previous, index.previous());
            throw error;
        }
    }

    private void mark(String state, String id, String previous) throws IOException {
        save("current.json", json.writeValueAsBytes(new Manifest(state, id, previous)));
    }

    private void save(String name, byte[] bytes) throws IOException {
        Path temp = Files.createTempFile(dir, "stats", ".tmp");
        try {
            Files.write(temp, bytes);
            try (var file = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                file.force(true);
            }
            Files.move(temp, dir.resolve(name), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
