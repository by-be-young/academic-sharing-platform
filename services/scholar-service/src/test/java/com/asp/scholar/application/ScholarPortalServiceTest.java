package com.asp.scholar.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.asp.commons.web.ApiException;
import com.asp.scholar.domain.OutputCounts;
import com.asp.scholar.domain.PanelState;
import com.asp.scholar.domain.ScholarPortal;
import com.asp.scholar.domain.ScholarProfile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 门户用例：板块独立降级、过期标记与基础档案不存在的边界。 */
class ScholarPortalServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration STALE_AFTER = Duration.ofDays(7);

    private static ScholarProfile profile() {
        return new ScholarProfile("1001", "示例学者", List.of("示例大学"), ScholarProfile.UNCLAIMED, null);
    }

    @Test
    @DisplayName("研究领域读取失败时只降级该板块，成果计数仍返回")
    void failedPanelDegradesOnlyItself() {
        ScholarReadPort port = new StubPort(Optional.of(profile())) {
            @Override
            public Dated<List<String>> researchFields(String scholarId) {
                throw new IllegalStateException("domain table unavailable");
            }
        };
        ScholarPortal portal = new ScholarPortalService(port, CLOCK, STALE_AFTER).read("1001");

        assertNull(portal.researchFields(), "不可用板块必须返回 null，不能伪装空列表");
        assertEquals(PanelState.UNAVAILABLE, portal.panelStatus().researchFields().state());
        assertNull(portal.panelStatus().researchFields().dataAsOf());
        assertEquals(new OutputCounts(2, 1, 0, 0), portal.outputCounts());
        assertEquals(PanelState.READY, portal.panelStatus().outputCounts().state());
        assertEquals(NOW.minusSeconds(60), portal.panelStatus().outputCounts().dataAsOf());
    }

    @Test
    @DisplayName("超过新鲜度阈值标记 stale 并保留旧值与旧时间")
    void expiredPanelIsStaleButKeepsValues() {
        Instant old = NOW.minus(Duration.ofDays(10));
        ScholarReadPort port = new StubPort(Optional.of(profile())) {
            @Override
            public Dated<OutputCounts> outputCounts(String scholarId) {
                return new Dated<>(new OutputCounts(1, 0, 0, 0), old);
            }
        };
        ScholarPortal portal = new ScholarPortalService(port, CLOCK, STALE_AFTER).read("1001");

        assertEquals(PanelState.STALE, portal.panelStatus().outputCounts().state());
        assertEquals(old, portal.panelStatus().outputCounts().dataAsOf());
        assertEquals(1, portal.outputCounts().paper());
    }

    @Test
    @DisplayName("基础档案不存在返回 404，不返回空壳门户")
    void missingScholarIsNotFound() {
        ScholarPortalService service = new ScholarPortalService(new StubPort(Optional.empty()), CLOCK, STALE_AFTER);
        ApiException failure = assertThrows(ApiException.class, () -> service.read("404"));
        assertEquals(404, failure.status());
    }

    @Test
    @DisplayName("公开门户只含契约字段，不带 h-index 等维护信息")
    void portalCarriesOnlyContractedFields() {
        ScholarPortal portal = new ScholarPortalService(new StubPort(Optional.of(profile())), CLOCK, STALE_AFTER)
            .read("1001");

        assertTrue(portal.scholar().institutionNames().contains("示例大学"));
        assertEquals("unclaimed", portal.scholar().claimState());
        assertNull(portal.scholar().orcid());
        assertEquals(1L, portal.version());
    }

    /** 可覆写的桩端口：默认两个板块都返回新鲜数据。 */
    private static class StubPort implements ScholarReadPort {
        private final Optional<ScholarProfile> profile;

        StubPort(Optional<ScholarProfile> profile) {
            this.profile = profile;
        }

        @Override
        public Optional<ScholarProfile> profile(String scholarId) {
            return profile;
        }

        @Override
        public Dated<List<String>> researchFields(String scholarId) {
            return new Dated<>(List.of("0812"), NOW);
        }

        @Override
        public Dated<OutputCounts> outputCounts(String scholarId) {
            return new Dated<>(new OutputCounts(2, 1, 0, 0), NOW.minusSeconds(60));
        }
    }
}
