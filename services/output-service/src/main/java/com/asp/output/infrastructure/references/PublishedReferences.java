package com.asp.output.infrastructure.references;

import com.asp.output.application.ReadOutputs.ReferenceSource;
import com.asp.output.domain.OutputRead.Person;
import com.asp.output.domain.OutputRead.References;
import com.asp.output.domain.OutputRead.Unavailable;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 读取 ETL 原子发布的公开参考快照，服务无需跨域查询或接收授权账号信息。 */
@Repository
class PublishedReferences implements ReferenceSource {
    private static final int SCHEMA_VERSION = 1;

    private final String configuredPath;
    private final ObjectMapper json;
    private final Object lock = new Object();
    private volatile Cached cached;

    PublishedReferences(@Value("${ASP_OUTPUT_REFERENCES:}") String configuredPath, ObjectMapper json) {
        this.configuredPath = configuredPath;
        // 快照由 ETL 生成，忽略未来新增的元信息字段，避免旧读取端因字段扩展整体失败。
        this.json = json.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * 读取公开参考投影。发布端以原子方式替换文件，缓存以文件标识、大小与修改时间判定失效，
     * 避免每次请求重新解析数万条学者与机构投影导致超时和堆溢出。
     */
    @Override
    public References load() {
        if (configuredPath.isBlank()) {
            throw new Unavailable("成果公开参考投影未配置");
        }
        Path path = Path.of(configuredPath);
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            Object fileKey = attributes.fileKey();
            long modifiedMillis = attributes.lastModifiedTime().toMillis();
            long size = attributes.size();
            Cached current = cached;
            if (matches(current, fileKey, modifiedMillis, size)) {
                return current.references();
            }
            synchronized (lock) {
                current = cached;
                if (matches(current, fileKey, modifiedMillis, size)) {
                    return current.references();
                }
                References references = read(path);
                cached = new Cached(fileKey, modifiedMillis, size, references);
                return references;
            }
        } catch (IOException failure) {
            throw new Unavailable("成果公开参考投影读取失败", failure);
        }
    }

    private static boolean matches(Cached current, Object fileKey, long modifiedMillis, long size) {
        return current != null && current.size() == size && current.modifiedMillis() == modifiedMillis
                && Objects.equals(current.fileKey(), fileKey);
    }

    private References read(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            var snapshot = json.readValue(input, Snapshot.class);
            if (snapshot == null || snapshot.schemaVersion() != SCHEMA_VERSION) {
                throw new Unavailable("成果公开参考投影格式不受支持");
            }
            var references = snapshot.references();
            if (references == null || references.approvedSources() == null) {
                throw new Unavailable("成果公开参考投影不完整");
            }
            if (references.scholars() == null || references.institutions() == null || references.fields() == null
                    || references.sourceLicenses() == null) {
                throw new Unavailable("成果公开参考投影不完整");
            }
            return new References(references.scholars(), references.institutions(), references.fields(),
                    references.sourceLicenses(), references.approvedSources());
        }
    }

    private record Cached(Object fileKey, long modifiedMillis, long size, References references) {}

    private record Snapshot(int schemaVersion, String dataAsOf, RawReferences references) {}

    private record RawReferences(Map<String, Person> scholars, Map<String, String> institutions,
                                 Map<String, String> fields, Map<String, String> sourceLicenses,
                                 Map<String, Boolean> approvedSources) {}
}