package com.asp.scholar.domain;

import java.util.List;

/**
 * 门户读模型：基础档案必定存在，两个可选板块在不可用时返回 null 并由 panelStatus 说明。
 * 局部失败不拖垮整页，见 SPEC-PORT-001 §2.2 M 与契约 getScholarPortal。
 */
public record ScholarPortal(
    ScholarProfile scholar,
    List<String> researchFields,
    OutputCounts outputCounts,
    PortalPanels panelStatus,
    long version
) {
    public record PortalPanels(PanelState researchFields, PanelState outputCounts) {
    }
}
