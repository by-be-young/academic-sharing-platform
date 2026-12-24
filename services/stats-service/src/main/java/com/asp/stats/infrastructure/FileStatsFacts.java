package com.asp.stats.infrastructure;

import com.asp.stats.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 只读数据面原子发布的统计卷。历史分页按内容摘要定位，不跟随最新清单漂移。 */
@Repository
public class FileStatsFacts implements PublicationStore {
    private final Path directory;
    private final ObjectMapper mapper;
    private record Manifest(String state, String current, String previous, boolean mock) {}

    public FileStatsFacts(@Value("${asp.stats.directory}") String directory, ObjectMapper mapper) {
        this.directory = Path.of(directory);
        this.mapper = mapper;
    }

    /** 当前文件损坏时尝试上一版；指定历史版本时禁止静默切换。 */
    @Override
    public Publication read(String key) {
        Path path = directory.resolve("manifest.json");
        if (Files.notExists(path)) {
            return Publication.missing("not_generated");
        }
        try {
            var manifest = mapper.readValue(path.toFile(), Manifest.class);
            if (manifest.state() == null || !java.util.Set.of("ready", "refreshing", "refresh_failed").contains(manifest.state())
                    || ("ready".equals(manifest.state()) && manifest.current() == null)) {
                return Publication.missing("refresh_failed");
            }
            if (key != null) {
                String digest = HexFormat.of().formatHex(Base64.getUrlDecoder().decode(key));
                return decode(digest, manifest.state(), manifest.mock());
            }
            if (manifest.current() == null) {
                return Publication.missing(manifest.state());
            }
            try {
                return decode(manifest.current(), manifest.state(), manifest.mock());
            } catch (IOException | IllegalArgumentException failure) {
                if (manifest.previous() == null) {
                    return Publication.missing("refresh_failed");
                }
                return decode(manifest.previous(), "refresh_failed", manifest.mock());
            }
        } catch (IOException | IllegalArgumentException failure) {
            return Publication.missing("refresh_failed");
        }
    }

    /** SHA-256 同时校验内容并提供 43 位不透明版本键，余下 21 位绑定查询范围。 */
    private Publication decode(String digest, String state, boolean mock) throws IOException {
        if (!digest.matches("[0-9a-f]{64}")) {
            throw new IOException("快照摘要格式错误");
        }
        byte[] bytes = Files.readAllBytes(directory.resolve(digest + ".json"));
        byte[] hash;
        try {
            hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        if (!HexFormat.of().formatHex(hash).equals(digest)) {
            throw new IOException("快照校验失败");
        }
        if (!(mapper.readTree(bytes) instanceof com.fasterxml.jackson.databind.node.ObjectNode data)) {
            throw new IOException("快照结构错误");
        }
        String version = data.path("metricVersion").asText();
        if (!"metric-v1".equals(version) || data.path("mock").asBoolean() != mock) {
            throw new IOException("快照口径或模拟标记不匹配");
        }
        data.remove("metricVersion");
        Instant generated = mapper.treeToValue(data.remove("generatedAt"), Instant.class);
        data.put("publishedSnapshot", true);
        // 发布卷按署名机构逐行记录，网络模型使用集合。校验原始字节后再适配。
        for (var output : data.path("outputs")) {
            for (var item : output.path("authorships")) {
                var author = (com.fasterxml.jackson.databind.node.ObjectNode) item;
                if (author.has("institutionId")) {
                    var id = author.remove("institutionId");
                    var ids = author.putArray("institutionIds");
                    if (!id.isNull()) ids.add(id);
                }
            }
        }
        var facts = mapper.treeToValue(data, StatsDataset.class);
        return new Publication(state, Base64.getUrlEncoder().withoutPadding().encodeToString(hash),
                version, generated, facts);
    }
}
