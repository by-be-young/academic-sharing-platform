package com.asp.scholar.appeal;

import java.util.List;

/** 契约 ClaimAppealRequest：version + reason + evidenceIds（至少 1 个）。 */
public record ClaimAppealRequest(long version, String reason, List<String> evidenceIds) {
}
