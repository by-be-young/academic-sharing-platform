package com.asp.scholar.domain;

import java.util.List;

/**
 * 门户学者基础档案：仅公开字段，不含 h-index、英文名、职称等未纳入契约的维护信息。
 * claimState 由有效门户授权推导，持久化口径见 SPEC-PORT-001 §2.2 A/B。
 */
public record ScholarProfile(
    String id,
    String name,
    List<String> institutionNames,
    String claimState,
    String orcid
) {
    public static final String UNCLAIMED = "unclaimed";
    public static final String CLAIMED = "claimed";
}
