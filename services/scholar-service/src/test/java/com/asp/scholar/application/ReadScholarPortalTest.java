package com.asp.scholar.application;

import static com.asp.scholar.domain.ScholarPortal.*;
import static org.junit.jupiter.api.Assertions.*;

import com.asp.scholar.application.ReadScholarPortal.Profiles;
import com.asp.scholar.application.ReadScholarPortal.PublishedOutputs;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** 验证门户授权、局部失败与空数据的区别。 */
class ReadScholarPortalTest {
    @Test
    void preservesReadyFieldsWhenCountsAreUnavailable() {
        var service = new ReadScholarPortal(profiles(false, "7", false), outputs(true));
        var portal = service.portal("1", null);

        assertEquals("claimed", portal.scholar().claimState());
        assertEquals(List.of("0812"), portal.researchFields());
        assertEquals("ready", portal.panelStatus().get("researchFields").state());
        Instant.parse(portal.panelStatus().get("researchFields").dataAsOf());
        assertNull(portal.outputCounts());
        assertEquals(new PanelStatus("unavailable", null), portal.panelStatus().get("outputCounts"));
    }

    @Test
    void preservesZeroCountsWhenAnotherPanelFails() {
        var service = new ReadScholarPortal(profiles(false, null, true), outputs(false));
        var portal = service.portal("1", null);
        assertNull(portal.researchFields());
        assertEquals(new PanelStatus("unavailable", null), portal.panelStatus().get("researchFields"));
        assertEquals(0L, portal.outputCounts().get("paper"));
    }

    @Test
    void limitsRestrictedPortalAndMaintenanceToActiveOwner() {
        var service = new ReadScholarPortal(profiles(true, "7", false), outputs(false));
        assertThrows(Forbidden.class, () -> service.portal("1", "8"));
        assertThrows(Forbidden.class, () -> service.outputs("1", null, null, 1, 20));
        assertThrows(Unauthenticated.class, () -> service.completeness("1", null));
        assertThrows(Forbidden.class, () -> service.completeness("1", "8"));
        assertThrows(Missing.class, () -> service.portal("2", null));
        assertEquals("张示例", service.portal("1", "7").scholar().name());
        assertEquals(List.of(new MissingItem("missingField", "orcid", "1"),
                        new MissingItem("unlinkedOutput", null, "102"), new MissingItem("missingSource", null, "101")),
                service.completeness("1", "7").missingItems());
        assertThrows(Forbidden.class, () ->
                new ReadScholarPortal(profiles(true, null, false), outputs(false)).completeness("1", "7"));
    }

    @Test
    void stalePanelsRetainTheirPublishedTimeAndExpireWithVisibilityOrGrant() {
        var profile = new AtomicReference<>(new Profile(
                new Scholar("1", "张示例", List.of(), "claimed", null), 7, false, "7", "71"));
        var broken = new AtomicBoolean(false);
        Profiles changingProfiles = new Profiles() {
            @Override public Optional<Profile> find(String id) { return Optional.of(profile.get()); }
            @Override public List<String> fields(Profile current) {
                if (broken.get()) {
                    throw new Unavailable("字段不可用");
                }
                return List.of("0812");
            }
            @Override public List<MissingItem> outputMaintenance(Profile current) { return List.of(); }
            @Override public Map<String, String> claimStates(Set<String> ids) { return Map.of(); }
        };
        var service = new ReadScholarPortal(changingProfiles, outputs(broken));
        var healthy = service.portal("1", "7");
        broken.set(true);
        var stale = service.portal("1", "7");
        assertEquals(healthy.outputCounts(), stale.outputCounts());
        assertEquals(healthy.researchFields(), stale.researchFields());
        assertEquals(new PanelStatus("stale", "2026-12-06T03:00:00Z"), stale.panelStatus().get("outputCounts"));
        assertEquals(new PanelStatus("stale", healthy.panelStatus().get("researchFields").dataAsOf()),
                stale.panelStatus().get("researchFields"));

        profile.set(new Profile(profile.get().scholar(), 8, true, "7", "71"));
        assertThrows(Forbidden.class, () -> service.portal("1", null));
        assertEquals(new PanelStatus("unavailable", null), service.portal("1", "7").panelStatus().get("outputCounts"));
        broken.set(false);
        service.portal("1", "7");
        broken.set(true);
        profile.set(new Profile(profile.get().scholar(), 8, true, "7", "72"));
        assertEquals(new PanelStatus("unavailable", null), service.portal("1", "7").panelStatus().get("outputCounts"));
    }

    @Test
    void validatesTypeAndBoundsWithoutChangingResponseShape() {
        var service = new ReadScholarPortal(profiles(false, null, false), outputs(false));
        assertEquals(100, service.outputs("1", null, "award", 2, 300).size());
        assertNull(service.outputs("1", null, null, 1, 20).nextCursor());
        var timeline = service.timeline("1", null, "paper", 2, 10);
        assertEquals(2, timeline.page());
        assertEquals(timeline, service.timeline("1", null, "paper", 2, 10));
        assertThrows(Invalid.class, () -> service.outputs("1", null, "other", 1, 20));
        assertThrows(Invalid.class, () -> service.outputs("1", null, "award", 0, 20));
        assertThrows(Invalid.class, () -> service.outputs("1", null, null, 1, 0));
    }

    @Test
    void validatesPublicCoauthorPagingAndCarriesSnapshotAcrossPages() {
        var observed = new AtomicReference<CoauthorPage>();
        var base = outputs(false);
        var coauthors = new PublishedOutputs() {
            @Override public PanelData<Map<String, Long>> counts(String id) { return base.counts(id); }
            @Override public OutputPage page(String id, String type, int page, int size) {
                return base.page(id, type, page, size);
            }
            @Override public CoauthorPage coauthors(String id, String snapshotId, int page, int size) {
                observed.set(new CoauthorPage(List.of(), 0, page, size, snapshotId));
                return observed.get();
            }
        };
        var service = new ReadScholarPortal(profiles(false, null, false), coauthors);

        var result = service.coauthors("1", null, "snapshot-1", 2, 200);
        assertEquals(new CoauthorPage(List.of(), 0, 2, 100, "snapshot-1"), result);
        assertEquals(result, observed.get());
        assertThrows(Invalid.class, () -> service.coauthors("1", null, null, 0, 20));
        assertThrows(Invalid.class, () -> service.coauthors("1", null, null, 1, 0));
        assertThrows(Missing.class, () -> service.coauthors("missing", null, null, 1, 20));
        assertThrows(Forbidden.class, () ->
                new ReadScholarPortal(profiles(true, "7", false), coauthors).coauthors("1", null, null, 1, 20));
    }

    private static Profiles profiles(boolean restricted, String owner, boolean failFields) {
        return new Profiles() {
            @Override public Optional<Profile> find(String id) {
                var scholar = new Scholar("1", "张示例", List.of("学院"), owner == null ? "unclaimed" : "claimed", null);
                return id.equals("1") ? Optional.of(new Profile(scholar, 7, restricted, owner, owner == null ? null : "71"))
                        : Optional.empty();
            }
            @Override public List<String> fields(Profile profile) {
                if (failFields) throw new Unavailable("测试板块不可用");
                return List.of("0812");
            }
            @Override public List<MissingItem> outputMaintenance(Profile profile) { return List.of(new MissingItem("unlinkedOutput", null, "102"), new MissingItem("missingSource", null, "101")); }
            @Override public Map<String, String> claimStates(Set<String> ids) { return Map.of(); }
        };
    }

    private static PublishedOutputs outputs(boolean failCounts) {
        return outputs(new AtomicBoolean(failCounts));
    }

    private static PublishedOutputs outputs(AtomicBoolean failCounts) {
        return new PublishedOutputs() {
            @Override public PanelData<Map<String, Long>> counts(String id) {
                if (failCounts.get()) throw new Unavailable("测试计数不可用");
                return new PanelData<>(Map.of("paper", 0L, "patent", 0L, "project", 0L, "award", 0L),
                        Instant.parse("2026-12-06T03:00:00Z"));
            }
            @Override public OutputPage page(String id, String type, int page, int size) {
                return new OutputPage(List.of(), 0);
            }
        };
    }
}
