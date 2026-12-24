package com.asp.output.infrastructure.references;

import com.asp.output.application.ReadOutputs.ReferenceSource;
import com.asp.output.domain.OutputRead.References;
import com.asp.output.domain.OutputRead.Unavailable;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 读取 ETL 原子发布的公开参考快照，服务无需跨域查询或接收授权账号信息。 */
@Repository
class PublishedReferences implements ReferenceSource {
    private final String configuredPath;
    private final ObjectMapper json;

    PublishedReferences(@Value("${ASP_OUTPUT_REFERENCES:}") String configuredPath, ObjectMapper json) {
        this.configuredPath = configuredPath;
        this.json = json;
    }

    @Override
    public References load() {
        if (configuredPath.isBlank()) {
            throw new Unavailable("成果公开参考投影未配置");
        }
        try (var input = Files.newInputStream(Path.of(configuredPath))) {
            var snapshot = json.readValue(input, Snapshot.class);
            if (snapshot == null || snapshot.schemaVersion() != 1 || snapshot.references() == null) {
                throw new Unavailable("成果公开参考投影格式不受支持");
            }
            JsonNode refsNode = snapshot.references();
            if (!refsNode.isObject() || !refsNode.path("approvedSources").isObject()) {
                throw new Unavailable("成果公开参考投影不完整");
            }
            var refs = json.treeToValue(refsNode, References.class);
            if (refs.scholars() == null || refs.institutions() == null || refs.fields() == null
                    || refs.sourceLicenses() == null) {
                throw new Unavailable("成果公开参考投影不完整");
            }
            return refs;
        } catch (IOException failure) {
            throw new Unavailable("成果公开参考投影读取失败", failure);
        }
    }

    private record Snapshot(int schemaVersion, String dataAsOf, JsonNode references) {}
}
