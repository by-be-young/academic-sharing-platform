package com.asp.scholar.application;

import com.asp.commons.web.ApiException;
import com.asp.commons.http.PublicSourceUrl;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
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
        if (hasFields) validateStrings(command.researchFields());
        if (hasFields && command.researchFields().stream().anyMatch(code -> code == null || code.isBlank())) {
            throw new ApiException(400, "研究领域代码不能为空");
        }
        return store.updatePortal(scholarId, accountId, command, key, trace);
    }

    public Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String key, String trace) {
        requireAccount(accountId);
        if (command.version() < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        if (!Set.of("public", "restricted").contains(command.portalInformation() == null ? "" : command.portalInformation())) {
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
        validateDetails(command.type(), command.typeDetails());
        validateStrings(command.keywords());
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
        if (command.sourceReferences() != null) {
            validateSources(command.sourceReferences(), true);
        }
        if (command.typeDetails() != null) {
            validateDetails(command.typeDetails().path("type").asText(), command.typeDetails());
        }
        validateStrings(command.keywords());
        return store.updateOutput(scholarId, outputId, accountId, command, key, trace);
    }

    public Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String key, String trace) {
        requireAccount(accountId);
        if (version < 1) {
            throw new ApiException(400, "version 必须为正整数");
        }
        return store.unlinkOutput(scholarId, outputId, accountId, version, key, trace);
    }

    private static void validateStrings(List<String> values) {
        if (values != null && (values.stream().anyMatch(v -> v == null || v.isBlank())
                || values.stream().distinct().count() != values.size())) {
            throw new ApiException(400, "数组元素须为非空且不重复的字符串");
        }
    }

    private static void requireAccount(String accountId) {
        if (accountId == null) {
            throw new ApiException(401, "需要登录");
        }
    }

    private static void validateCommon(String type, String title, DateInput date, List<String> sources,
                                       boolean requireSources) {
        if (!TYPES.contains(type == null ? "" : type)) {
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
        if (!Set.of("year", "month", "day", "unknown").contains(precision == null ? "" : precision)) {
            throw new ApiException(400, "日期精度无效");
        }
        boolean valid = switch (precision) {
            case "year" -> date.value() != null && YEAR.matcher(date.value()).matches();
            case "month" -> date.value() != null && MONTH.matcher(date.value()).matches();
            case "day" -> date.value() != null && DAY.matcher(date.value()).matches();
            default -> date.value() == null;
        };
        if (valid && !"unknown".equals(precision)) {
            // ISO 解析允许公元 0 年，业务年份按 1～9999 收敛，与 awardYear 口径一致。
            int year = Integer.parseInt(date.value().substring(0, 4));
            valid = year >= 1 && year <= 9999;
        }
        try {
            if (valid && "day".equals(precision)) java.time.LocalDate.parse(date.value());
            if (valid && "month".equals(precision)) java.time.YearMonth.parse(date.value());
        } catch (java.time.DateTimeException failure) {
            valid = false;
        }
        if (!valid) {
            throw new ApiException(400, "日期值与精度不匹配，未知日期必须为空");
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
            if (!PublicSourceUrl.isUsable(value)) throw new ApiException(400, "来源引用必须为公开 http(s) 地址");
        }
        if (sources.stream().distinct().count() != sources.size()) {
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
        for (String field : List.of("doi", "venue", "patentNumber", "legalStatus", "projectNumber",
                "principal", "category", "awardName", "level")) {
            JsonNode value = details.get(field);
            if (value != null && !value.isNull() && !value.isTextual()) {
                throw new ApiException(400, "typeDetails." + field + " 必须为字符串或 null");
            }
        }
        for (String field : List.of("keywords", "inventors", "applicants", "recipients", "relatedOutputIds")) {
            JsonNode value = details.get(field);
            if (value != null) {
                if (!value.isArray()) throw new ApiException(400, "typeDetails." + field + " 必须为数组");
                for (JsonNode item : value) {
                    if (!item.isTextual() || item.asText().isBlank()) {
                        throw new ApiException(400, "typeDetails." + field + " 元素必须为非空字符串");
                    }
                }
            }
        }
        for (String field : List.of("applicationDate", "grantDate", "startDate", "endDate")) {
            JsonNode value = details.get(field);
            if (value != null) {
                if (!value.isObject() || !value.has("value") || !value.hasNonNull("precision")
                        || !value.get("precision").isTextual()
                        || (!value.get("value").isNull() && !value.get("value").isTextual())) {
                    throw new ApiException(400, "typeDetails." + field + " 日期结构无效");
                }
                var date = new DateInput(value.get("value").isNull() ? null : value.get("value").asText(),
                        value.get("precision").asText());
                validateDate(date);
                if (!field.equals("grantDate") && !Set.of("day", "unknown").contains(date.precision())) {
                    throw new ApiException(400, "typeDetails." + field + " 仅支持 day 或 unknown 精度");
                }
            }
        }
        JsonNode citations = details.get("citationCount");
        if (citations != null && !citations.isNull()
                && (!citations.isIntegralNumber() || !citations.canConvertToInt() || citations.asInt() < 0)) {
            throw new ApiException(400, "citationCount 必须为非负整数或 null");
        }
        JsonNode awardYear = details.get("awardYear");
        if (awardYear != null && !awardYear.isNull()
                && (!awardYear.isIntegralNumber() || !awardYear.canConvertToInt() || awardYear.asInt() < 1 || awardYear.asInt() > 9999)) {
            throw new ApiException(400, "awardYear 必须为 1 至 9999 的整数或 null");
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

    private static void validateDetailsShape(JsonNode details) {
        if (details == null || !details.isObject() || !details.hasNonNull("type")) {
            throw new ApiException(400, "typeDetails.type 必填");
        }
    }

    private static void requireField(JsonNode details, String field) {
        if (!details.has(field)) {
            throw new ApiException(400, "typeDetails 缺少 " + field);
        }
    }
}
