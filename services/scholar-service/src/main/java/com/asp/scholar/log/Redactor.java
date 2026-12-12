package com.asp.scholar.log;

import java.util.regex.Pattern;

/** 日志脱敏：材料内容、令牌与个人信息不得进入公开日志（C1-08 验收第 4 条）。 */
public final class Redactor {

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._-]+");
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{6,}");

    private Redactor() {
    }

    public static String sanitize(String message) {
        if (message == null) {
            return null;
        }
        String s = BEARER.matcher(message).replaceAll("Bearer ***");
        s = EMAIL.matcher(s).replaceAll("***@***");
        s = LONG_DIGITS.matcher(s).replaceAll("***");
        return s;
    }

    public static String claimEvent(String claimId, String action, String status) {
        return sanitize("claim=%s action=%s status=%s".formatted(claimId, action, status));
    }
}
