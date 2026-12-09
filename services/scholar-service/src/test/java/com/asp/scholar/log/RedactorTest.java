package com.asp.scholar.log;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RedactorTest {

    @Test
    @DisplayName("邮箱与令牌被脱敏")
    void masksEmailAndToken() {
        String line = Redactor.sanitize("user a@example.org token Bearer abc.def-123 phone 13800138000");
        assertThat(line).doesNotContain("a@example.org");
        assertThat(line).doesNotContain("abc.def-123");
        assertThat(line).doesNotContain("13800138000");
        assertThat(line).contains("***@***");
        assertThat(line).contains("Bearer ***");
    }

    @Test
    @DisplayName("申请事件日志不含个人信息")
    void claimEventHasNoPii() {
        String line = Redactor.claimEvent("claim-1", "approve", "approved");
        assertThat(line).isEqualTo("claim=claim-1 action=approve status=approved");
    }
}
