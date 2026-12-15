package com.asp.scholar.claim;

import java.util.List;

/** 契约 ClaimRequest（提交申请）。 */
public record ClaimRequest(
        String scholarId,
        List<String> evidenceIds,
        String previousApplicationId,
        String applicantName,
        String institution,
        String contactEmail,
        String statement,
        List<String> selectedOutputIds) {
}
