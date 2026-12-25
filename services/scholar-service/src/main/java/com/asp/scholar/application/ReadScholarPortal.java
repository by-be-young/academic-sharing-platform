package com.asp.scholar.application;

import static com.asp.scholar.domain.ScholarPortal.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** 编排门户基础信息、独立面板与对象级授权。 */
@Service
public class ReadScholarPortal {
    private static final Logger LOG = LoggerFactory.getLogger(ReadScholarPortal.class);
    private static final List<String> TYPES = List.of("paper", "patent", "project", "award");

    public interface Profiles {
        Optional<Profile> find(String id);
        List<String> fields(Profile profile);
        List<com.asp.scholar.domain.ScholarPortal.MissingItem> outputMaintenance(Profile profile);
        Map<String, String> claimStates(Set<String> scholarIds);
    }

    public interface PublishedOutputs {
        PanelData<Map<String, Long>> counts(String scholarId);
        OutputPage page(String scholarId, String type, int page, int size);

        /** 按公开成果快照统计合作者；默认实现保留旧测试替身的兼容性。 */
        default CoauthorPage coauthors(String scholarId, String snapshotId, int page, int size) {
            throw new UnsupportedOperationException("coauthor index is not configured");
        }
    }

    private final Profiles profiles;
    private final PublishedOutputs outputs;
    private final PanelCache<List<String>> previousFields = new PanelCache<>();
    private final PanelCache<Map<String, Long>> previousCounts = new PanelCache<>();

    public ReadScholarPortal(Profiles profiles, PublishedOutputs outputs) {
        this.profiles = profiles;
        this.outputs = outputs;
    }

    public Portal portal(String id, String accountId) {
        Profile profile = visible(id, accountId);
        var fields = panel("researchFields", profile, previousFields,
                () -> new PanelData<>(profiles.fields(profile), profile.updatedAt()));
        var counts = panel("outputCounts", profile, previousCounts, () -> outputs.counts(id));
        return new Portal(profile.scholar(), fields.value(), counts.value(),
                Map.of("researchFields", fields.status(), "outputCounts", counts.status()), profile.version());
    }

    public Outputs outputs(String id, String accountId, String type, int page, int size) {
        visible(id, accountId);
        int effectiveSize = Math.min(size, 100);
        if (page < 1 || size < 1 || (type != null && !TYPES.contains(type))) {
            throw new Invalid();
        }
        var result = outputs.page(id, type, page, effectiveSize);
        var ids = result.items().stream().flatMap(item -> item.authors().stream())
                .map(SignedAuthor::id).collect(Collectors.toSet());
        var states = profiles.claimStates(ids);
        if (!states.keySet().equals(ids)) {
            throw new Unavailable("作者认领状态读取不完整");
        }
        var items = result.items().stream().map(item -> new OutputSummary(item.id(), item.type(), item.title(),
                item.authors().stream().map(author -> new Author(author.id(), author.name(), author.institutionNames(),
                        states.get(author.id()))).toList(), item.relatedDate(), item.citationCount())).toList();
        return new Outputs(items, result.total(), page, effectiveSize, null);
    }

    public Timeline timeline(String id, String accountId, String type, int page, int size) {
        var result = outputs(id, accountId, type, page, size);
        return new Timeline(result.items(), result.total(), result.page(), result.size());
    }

    /** 公开合作者只读取公开档案和成果投影，分页序列由成果读模型快照固定。 */
    public CoauthorPage coauthors(String id, String accountId, String snapshotId, int page, int size) {
        visible(id, accountId);
        int effectiveSize = Math.min(size, 100);
        if (page < 1 || size < 1) {
            throw new Invalid();
        }
        return outputs.coauthors(id, snapshotId, page, effectiveSize);
    }

    public Completeness completeness(String id, String accountId) {
        if (accountId == null) {
            throw new Unauthenticated();
        }
        Profile profile = requireProfile(id);
        // 每次读取有效授权。会话身份或管理员角色本身不构成维护资格。
        if (!profile.belongsTo(accountId)) {
            throw new Forbidden();
        }
        var items = new ArrayList<MissingItem>();
        if (profile.scholar().orcid() == null) {
            items.add(new MissingItem("missingField", "orcid", id));
        }
        if (profile.scholar().institutionNames().isEmpty()) {
            items.add(new MissingItem("missingField", "institutionNames", id));
        }
        if (profiles.fields(profile).isEmpty()) {
            items.add(new MissingItem("missingField", "researchFields", id));
        }
        items.addAll(profiles.outputMaintenance(profile));
        return new Completeness(List.copyOf(items));
    }

    private Profile requireProfile(String id) {
        return profiles.find(id).orElseThrow(Missing::new);
    }

    private Profile visible(String id, String accountId) {
        Profile profile = requireProfile(id);
        if (profile.restricted() && !profile.belongsTo(accountId)) {
            throw new Forbidden();
        }
        return profile;
    }

    /** 面板回退仅使用同一档案版本和有效授权下最近一次成功的实际读数。 */
    private <T> Panel<T> panel(String name, Profile profile, PanelCache<T> cache, Supplier<PanelData<T>> read) {
        try {
            var value = read.get();
            cache.put(profile, value);
            return new Panel<>(value.value(), new PanelStatus("ready", value.dataAsOf().toString()));
        } catch (Unavailable failure) {
            LOG.warn("门户面板不可用 panel={}", name);
            var previous = cache.get(profile);
            return previous == null ? new Panel<>(null, new PanelStatus("unavailable", null))
                    : new Panel<>(previous.value(), new PanelStatus("stale", previous.dataAsOf().toString()));
        }
    }

    private record Panel<T>(T value, PanelStatus status) {}

    /** 只缓存独立面板，不缓存门户对象或其可见性判断。 */
    private static final class PanelCache<T> {
        private static final int CAPACITY = 512;
        private final Map<String, Cached<T>> entries = new LinkedHashMap<>(16, 0.75f, true);

        synchronized PanelData<T> get(Profile profile) {
            String id = profile.scholar().id();
            var entry = entries.get(id);
            if (entry != null && !entry.profile().equals(profile)) {
                entries.remove(id);
                return null;
            }
            return entry == null ? null : entry.data();
        }

        synchronized void put(Profile profile, PanelData<T> data) {
            entries.put(profile.scholar().id(), new Cached<>(profile, data));
            if (entries.size() > CAPACITY) {
                entries.remove(entries.keySet().iterator().next());
            }
        }

        private record Cached<T>(Profile profile, PanelData<T> data) {}
    }
}
