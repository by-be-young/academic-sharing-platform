package com.asp.output.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** 相关成果查询结果：basis 说明可解释依据，契约只允许 publicTitleAndKeywords。 */
public record RelatedResults(List<OutputDetail.Summary> items, String basis) {
    public static final String BASIS_PUBLIC_TITLE_AND_KEYWORDS = "publicTitleAndKeywords";

    public static RelatedResults of(List<OutputDetail.Summary> items) {
        return new RelatedResults(items, BASIS_PUBLIC_TITLE_AND_KEYWORDS);
    }
}
