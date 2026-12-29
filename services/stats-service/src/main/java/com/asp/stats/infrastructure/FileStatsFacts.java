package com.asp.stats.infrastructure;

import com.asp.stats.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.util.StdConverter;
import java.io.IOException;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    // Jackson 按条转换署名，不同时保留整卷字节、JSON 树和领域对象。
    private record Payload(String metricVersion, Instant generatedAt, Instant dataAsOf, boolean mock,
                           Map<Long, String> fieldCodes, Set<Long> claimedScholarIds,
                           List<StatsDataset.Institution> institutions,
                           @JsonDeserialize(contentConverter = OutputConverter.class)
                           List<StatsDataset.OutputFact> outputs) {}

    private record Output(long id, String type, Integer year, boolean simulated,
                          List<Author> authorships, List<Long> fieldIds) {}

    private record Author(long scholarId, String scholarName, Long institutionId, Set<Long> institutionIds) {
        StatsDataset.Authorship toFact() {
            var ids = institutionId != null ? Set.of(institutionId)
                    : institutionIds != null ? institutionIds : Set.<Long>of();
            return new StatsDataset.Authorship(scholarId, scholarName, ids);
        }
    }

    static final class OutputConverter extends StdConverter<Output, StatsDataset.OutputFact> {
        @Override
        public StatsDataset.OutputFact convert(Output row) {
            return new StatsDataset.OutputFact(row.id(), row.type(), row.year(), row.simulated(),
                    row.authorships().stream().map(Author::toFact).toList(), row.fieldIds());
        }
    }

    private record FileVersion(String digest, long size, FileTime modified, Object fileKey) {}
    private FileVersion cachedVersion;
    private Publication cached;

    /** 单次只解析一卷，缓存最近一份已校验的不可变事实。每次请求仍读取清单状态并检查卷是否被替换。 */
    private synchronized Publication decode(String digest, String state, boolean mock) throws IOException {
        if (!digest.matches("[0-9a-f]{64}")) {
            throw new IOException("快照摘要格式错误");
        }
        Path file = directory.resolve(digest + ".json");
        var attrs = Files.readAttributes(file, BasicFileAttributes.class);
        var version = new FileVersion(digest, attrs.size(), attrs.lastModifiedTime(), attrs.fileKey());
        if (version.equals(cachedVersion) && cached.facts().mock() == mock) {
            return new Publication(state, cached.key(), cached.metricVersion(), cached.generatedAt(), cached.facts());
        }

        MessageDigest checksum;
        try {
            checksum = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        Payload data;
        try (var stream = new DigestInputStream(Files.newInputStream(file), checksum)) {
            // 读至 EOF，连同末尾空白一起校验。
            data = mapper.readerFor(Payload.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(stream);
        }
        byte[] hash = checksum.digest();
        if (!HexFormat.of().formatHex(hash).equals(digest)) {
            throw new IOException("快照校验失败");
        }
        if (data == null || !"metric-v1".equals(data.metricVersion()) || data.mock() != mock
                || data.generatedAt() == null || data.dataAsOf() == null || data.outputs() == null
                || data.institutions() == null || data.fieldCodes() == null || data.claimedScholarIds() == null) {
            throw new IOException("快照结构、口径或模拟标记不匹配");
        }
        var facts = new StatsDataset(data.outputs(), data.institutions(), data.fieldCodes(),
                data.claimedScholarIds(), data.dataAsOf(), mock, true);
        cached = new Publication(state, Base64.getUrlEncoder().withoutPadding().encodeToString(hash),
                data.metricVersion(), data.generatedAt(), facts);
        cachedVersion = version;
        return cached;
    }
}
