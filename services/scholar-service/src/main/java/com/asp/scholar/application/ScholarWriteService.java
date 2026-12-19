package com.asp.scholar.application;

import com.asp.commons.web.ApiException;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** 门户维护写操作的前置校验；对象授权与乐观锁由持久化层在同一事务内完成。 */
@Service
public class ScholarWriteService {
    private static final Set<String> TYPES = Set.of("paper", "patent", "project", "award");
    private static final Pattern ORCID = Pattern.compile("^\\d{4}-\\d{4}-\\d{4}-\\d{3}[\\dX]$");
    private static final Pattern YEAR = Pattern.compile("^\\d{4}$");
    private static final Pattern MONTH = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Pattern DAY = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$");

    private final ScholarWriteStore store;

    public ScholarWriteService(ScholarWriteStore store) {
        this.store = store;
    }

    public Receipt updatePortal(String scholarId, String accountId, PortalCommand command, String key, String trace) {
        requireAccount(accountId);
        if (command.version() < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        boolean hasName = command.namePresent();
        boolean hasOrcid = command.orcidPresent();
        boolean hasFields = command.fieldsPresent();
        if (!hasName && !hasOrcid && !hasFields) {
            throw new ApiException(400, "至少提交一个可更新字段");
        }
        if (hasName && (command.name() == null || command.name().isBlank())) {
            throw new ApiException(400, "姓名不能为空");
        }
        if (hasOrcid && command.orcid() != null && !ORCID.matcher(command.orcid()).matches()) {
            throw new ApiException(400, "ORCID 格式不正确");
        }
        if (hasFields && command.researchFields() == null) {
            throw new ApiException(400, "researchFields 必须为数组");
        }
        if (hasFields && command.researchFields().stream().anyMatch(code -> code == null || code.isBlank())) {
            throw new ApiException(400, "研究领域代码不能为空");
        }
        if (hasFields && command.researchFields().stream().distinct().count() != command.researchFields().size()) {
            throw new ApiException(400, "研究领域代码不得重复");
        }
        return store.updatePortal(scholarId, accountId, command, key, trace);
    }

    public Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String key,
                                 String trace) {
        requireAccount(accountId);
        if (command.version() < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        if (!Set.of("public", "restricted").contains(command.portalInformation())) {
            throw new ApiException(400, "portalInformation 取值无效");
        }
        if (!"authorized_only".equals(command.claimEvidence())) {
            throw new ApiException(400, "claimEvidence 固定为 authorized_only");
        }
        return store.setVisibility(scholarId, accountId, command, key, trace);
    }

    public Receipt createOutput(String scholarId, String accountId, OutputCreate command, String key, String trace) {
        requireAccount(accountId);
        validateCommon(command.type(), command.title(), command.relatedDate(), command.sourceReferences(), true);
        validateKeywords(command.keywords());
        validateDetails(command.type(), command.typeDetails());
        return store.createOutput(scholarId, accountId, command, key, trace);
    }

    public Receipt updateOutput(String scholarId, String outputId, String accountId, OutputUpdate command,
                                String key, String trace) {
        requireAccount(accountId);
        if (command.version() < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        boolean hasChange = command.title() != null || command.relatedDate() != null
                || command.abstractPresent() || command.keywords() != null
                || command.typeDetails() != null || command.sourceReferences() != null;
        if (!hasChange) {
            throw new ApiException(400, "至少提交一个可更新字段");
        }
        if (command.title() != null && command.title().isBlank()) {
            throw new ApiException(400, "标题不能为空");
        }
        if (command.relatedDate() != null) {
            validateDate(command.relatedDate());
        }
        validateKeywords(command.keywords());
        if (command.sourceReferences() != null) {
            validateSources(command.sourceReferences(), true);
        }
        if (command.typeDetails() != null) {
            validateDetailsShape(command.typeDetails());
        }
        return store.updateOutput(scholarId, outputId, accountId, command, key, trace);
    }

    public Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String key,
                                String trace) {
        requireAccount(accountId);
        if (version < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        return store.unlinkOutput(scholarId, outputId, accountId, version, key, trace);
    }

    private static void requireAccount(String accountId) {
        if (accountId == null) {
            throw new ApiException(401, "需要登录");
        }
    }

    private static void validateCommon(String type, String title, DateInput date, List<String> sources,
                                       boolean requireSources) {
        if (!TYPES.contains(type)) {
            throw new ApiException(400, "成果类型无效");
        }
        if (title == null || title.isBlank()) {
            throw new ApiException(400, "标题不能为空");
        }
        validateDate(date);
        validateSources(sources, requireSources);
    }

    private static void validateDate(DateInput date) {
        if (date == null) {
            throw new ApiException(400, "relatedDate 必填");
        }
        String precision = date.precision();
        if (!Set.of("year", "month", "day", "unknown").contains(precision)) {
            throw new ApiException(400, "日期精度无效");
        }
        boolean valid = switch (precision) {
            case "year" -> date.value() != null && YEAR.matcher(date.value()).matches()
                    && yearInRange(date.value());
            case "month" -> date.value() != null && MONTH.matcher(date.value()).matches()
                    && yearInRange(date.value().substring(0, 4));
            case "day" -> date.value() != null && DAY.matcher(date.value()).matches() && validDay(date.value());
            default -> date.value() == null;
        };
        if (!valid) {
            throw new ApiException(400, "日期值与精度不匹配，未知日期必须为空");
        }
    }

    private static boolean yearInRange(String value) {
        int year = Integer.parseInt(value);
        return year >= 1 && year <= 9999;
    }

    private static boolean validDay(String value) {
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }

    /** 关键词按契约必须为非空字符串且不重复；空数组表示保持无关键词。 */
    private static void validateKeywords(List<String> keywords) {
        if (keywords == null) {
            return;
        }
        if (keywords.stream().anyMatch(keyword -> keyword == null || keyword.isBlank())) {
            throw new ApiException(400, "关键词不能为空");
        }
        if (keywords.stream().distinct().count() != keywords.size()) {
            throw new ApiException(400, "关键词不得重复");
        }
    }

    private static void validateSources(List<String> sources, boolean required) {
        if (sources == null || sources.isEmpty()) {
            if (required) {
                throw new ApiException(400, "至少提供一条来源引用");
            }
            return;
        }
        for (String value : sources) {
            try {
                URI uri = URI.create(value);
                if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null) {
                    throw new ApiException(400, "来源引用必须为公开 http(s) 地址");
                }
            } catch (IllegalArgumentException failure) {
                throw new ApiException(400, "来源引用必须为合法 URL");
            }
        }
        if (sources.stream().map(value -> value.toLowerCase(Locale.ROOT)).distinct().count() != sources.size()) {
            throw new ApiException(400, "来源引用不得重复");
        }
    }

    private static void validateDetails(String type, JsonNode details) {
        if (details == null || !details.isObject()) {
            throw new ApiException(400, "typeDetails 必须为对象");
        }
        validateDetailsShape(details);
        if (!type.equals(details.path("type").asText())) {
            throw new ApiException(400, "typeDetails.type 必须与成果类型一致");
        }
    }

    /** 更新时也按 typeDetails 自身判别类型校验必填专属字段，具体成果类型由持久层核对。 */
    private static void validateDetailsShape(JsonNode details) {
        if (details == null || !details.isObject() || !details.hasNonNull("type")) {
            throw new ApiException(400, "typeDetails.type 必填");
        }
        String type = details.path("type").asText();
        if (!TYPES.contains(type)) {
            throw new ApiException(400, "typeDetails.type 无效");
        }
        switch (type) {
            case "patent" -> requireField(details, "patentNumber");
            case "project" -> requireField(details, "projectNumber");
            case "award" -> requireField(details, "awardName");
            default -> {
                // 论文的 doi/venue 允许为 null，但契约要求字段存在。
                if (!details.has("doi") || !details.has("venue")) {
                    throw new ApiException(400, "论文 typeDetails 缺少 doi 或 venue");
                }
            }
        }
    }

    private static void requireField(JsonNode details, String field) {
        if (!details.has(field)) {
            throw new ApiException(400, "typeDetails 缺少 " + field);
        }
    }
}