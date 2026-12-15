package com.asp.scholar.api;

import com.asp.scholar.application.ClaimData.*;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ClaimRules.Decision;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import static com.asp.scholar.domain.ClaimProblem.require;

/** 在 HTTP 边界拒绝缺失字段、类型强制转换及额外身份字段。 */
final class ClaimInputs {
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private ClaimInputs() {}

    static Submit submit(JsonNode body) {
        fields(body, "scholarId", "evidenceIds", "previousApplicationId", "applicantName", "institution",
                "contactEmail", "statement", "selectedOutputIds");
        String contact = text(body.get("contactEmail"), 1, 320, "contactEmail");
        require(EMAIL.matcher(contact).matches(), 42201, "contactEmail 格式不正确");
        Snapshot snapshot = new Snapshot(text(body.get("applicantName"), 1, 255, "applicantName"),
                body.get("institution").isNull() ? null : text(body.get("institution"), 1, 255, "institution"),
                contact, text(body.get("statement"), 0, 1024, "statement"));
        JsonNode previous = body.get("previousApplicationId");
        return new Submit(id(body.get("scholarId")), ids(body.get("evidenceIds"), false, false),
                previous.isNull() ? null : id(previous), snapshot, ids(body.get("selectedOutputIds"), false, true));
    }

    static Supplement supplement(JsonNode body) {
        fields(body, "version", "evidenceIds");
        return new Supplement(version(body), ids(body.get("evidenceIds"), true, true));
    }

    static Appeal appeal(JsonNode body) {
        fields(body, "version", "reason", "evidenceIds");
        return new Appeal(version(body), text(body.get("reason"), 1, 1024, "reason"),
                ids(body.get("evidenceIds"), true, true));
    }

    static Review review(JsonNode body) {
        fields(body, "version", "decision", "reason", "checkClear", "checkValid", "checkConsistent");
        String decision = text(body.get("decision"), 1, 7, "decision");
        require("approve".equals(decision) || "reject".equals(decision), 42201, "审核决定取值无效");
        return new Review(version(body), Decision.valueOf(decision), text(body.get("reason"), 1, 1024, "reason"),
                flag(body.get("checkClear")), flag(body.get("checkValid")), flag(body.get("checkConsistent")));
    }

    static long id(String id) {
        require(ID.matcher(id).matches(), 40001, "资源标识格式不正确");
        try {
            long number = Long.parseLong(id);
            require(number > 0 && id.equals(Long.toString(number)), 40401, "资源不存在");
            return number;
        } catch (NumberFormatException unknown) {
            throw new ClaimProblem(40401, "资源不存在");
        }
    }

    private static long id(JsonNode value) {
        require(value.isTextual(), 42201, "资源标识须为字符串");
        return id(value.textValue());
    }

    private static List<Long> ids(JsonNode value, boolean required, boolean unique) {
        require(value.isArray() && (!required || !value.isEmpty()), 42201, "材料或成果标识列表格式不正确");
        var ids = new ArrayList<Long>();
        for (var item : value) {
            ids.add(id(item));
        }
        require(!unique || new HashSet<>(ids).size() == ids.size(), 42201, "材料或成果标识不得重复");
        return List.copyOf(ids);
    }

    private static void fields(JsonNode body, String... names) {
        require(body.isObject() && body.size() == names.length, 42201, "请求字段不完整或包含未知字段");
        for (String name : names) {
            require(body.has(name), 42201, "缺少字段 " + name);
        }
    }

    private static String text(JsonNode field, int min, int max, String name) {
        require(field.isTextual(), 42201, name + " 须为字符串");
        String value = field.textValue();
        int length = value.codePointCount(0, value.length());
        require(length >= min && length <= max && (min == 0 || !value.isBlank()),
                42201, name + " 长度不符合要求");
        return value;
    }

    private static long version(JsonNode body) {
        JsonNode version = body.get("version");
        require(version.isIntegralNumber() && version.canConvertToLong() && version.longValue() > 0,
                42201, "version 须为正整数");
        return version.longValue();
    }

    private static boolean flag(JsonNode value) {
        require(value.isBoolean(), 42201, "三项审核勾选须为布尔值");
        return value.booleanValue();
    }
}
