package com.asp.output.application;

import com.asp.commons.security.Identity;
import com.asp.commons.web.ApiException;
import com.asp.output.domain.OutputAccess;
import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.OutputSnapshot;
import com.asp.output.domain.RelatedResults;
import com.asp.output.domain.SourceCompleteness;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 成果只读用例：详情、相关成果与来源完整度共用一次快照加载。
 * 对象权限在此统一判定；缺失字段按契约返回空值，不补齐、不推测。
 */
public class OutputReadService {

    /** 来源完整度判定口径版本；当前为最小规则，字段清单随 SPEC-ETL-001 同步。 */
    static final String COMPLETENESS_RULE_VERSION = "SRC-COMP-1";
    private static final int RELATED_LIMIT = 10;

    private final OutputReadPort port;

    public OutputReadService(OutputReadPort port) {
        this.port = port;
    }

    public OutputDetail detail(String id, Identity identity) {
        OutputSnapshot snapshot = load(id, identity);
        return new OutputDetail(
            snapshot.summary(),
            snapshot.abstractText(),
            snapshot.sources(),
            snapshot.typeDetails(),
            snapshot.authorships(),
            snapshot.institutions(),
            snapshot.fields(),
            snapshot.keywords(),
            port.related(snapshot, RELATED_LIMIT));
    }

    public RelatedResults related(String id, Identity identity) {
        OutputSnapshot snapshot = load(id, identity);
        return RelatedResults.of(port.related(snapshot, RELATED_LIMIT));
    }

    public SourceCompleteness sourceCompleteness(String id, Identity identity) {
        OutputSnapshot snapshot = load(id, identity);
        return new SourceCompleteness(
            snapshot.sources().size(),
            snapshot.registeredSourceCount(),
            missingFields(snapshot),
            COMPLETENESS_RULE_VERSION);
    }

    /** 缺失字段用契约字段名报告；未知精度也算日期缺失。 */
    private static List<String> missingFields(OutputSnapshot snapshot) {
        List<String> missing = new ArrayList<>();
        if (snapshot.title() == null || snapshot.title().isBlank()) {
            missing.add("summary.title");
        }
        if (OutputDetail.RelatedDate.UNKNOWN.equals(snapshot.relatedDate().precision())) {
            missing.add("summary.relatedDate");
        }
        if (snapshot.authorships().isEmpty()) {
            missing.add("authorships");
        }
        if (snapshot.institutions().isEmpty()) {
            missing.add("institutions");
        }
        if (snapshot.fields().isEmpty()) {
            missing.add("fields");
        }
        if (snapshot.abstractText() == null || snapshot.abstractText().isBlank()) {
            missing.add("abstract");
        }
        if (snapshot.sources().isEmpty()) {
            missing.add("sources");
        }
        return List.copyOf(missing);
    }

    private OutputSnapshot load(String id, Identity identity) {
        Optional<Long> parsed = parseId(id);
        OutputSnapshot snapshot = parsed.flatMap(port::load)
            .orElseThrow(() -> ApiException.notFound("Output not found"));
        if (!OutputAccess.canRead(snapshot.publicVisible(), identity, snapshot.authorScholarIds())) {
            throw ApiException.forbidden("Output access denied");
        }
        return snapshot;
    }

    private static Optional<Long> parseId(String id) {
        try {
            return Optional.of(Long.parseLong(id));
        } catch (NumberFormatException notNumeric) {
            return Optional.empty();
        }
    }
}
