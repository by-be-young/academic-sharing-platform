package com.asp.output.application;

import static com.asp.output.domain.OutputRead.*;

import com.asp.commons.http.PublicSourceUrl;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 将成果事实和发布端参考数据组装为四类详情和独立的辅助读接口。 */
@Service
public class ReadOutputs {
    private static final References EMPTY_REFERENCES = new References(Map.of(), Map.of(), Map.of(), Map.of());
    private static final RelatedOutputRanker RANKER = new RelatedOutputRanker();
    private static final int RELATED_LIMIT = 10;

    public interface Store {
        Details detail(String id);
        List<Core> related(String id);
        List<SourceFact> sources(String id);
    }

    public interface ReferenceSource {
        References load();
    }

    private final Store store;
    private final ReferenceSource referenceSource;
    private final String rules;

    public ReadOutputs(Store store, ReferenceSource referenceSource,
                       @Value("${ASP_OUTPUT_COMPLETENESS_RULE_VERSION:1}") String rules) {
        this.store = store;
        this.referenceSource = referenceSource;
        if (rules.isBlank()) {
            throw new IllegalArgumentException("来源完整度规则版本不能为空");
        }
        this.rules = rules;
    }

    public VersionedDetail detail(String id) {
        var facts = store.detail(id);
        var core = facts.core();
        var extension = facts.extension();
        boolean touchesReferences = !core.signatures().isEmpty() || !facts.fieldIds().isEmpty()
                || facts.sources().stream().anyMatch(source -> PublicSourceUrl.isUsable(source.url()))
                || extension.get("principalId") != null || extension.get("institutionId") != null
                || facts.linked().stream().anyMatch(item -> !item.signatures().isEmpty());
        var refs = touchesReferences ? referenceSource.load() : EMPTY_REFERENCES;
        List<String> keywords = strings(extension.get("keywords"));
        var authorships = core.signatures().stream().map(signature -> new Authorship(signature.scholarId(),
                scholar(refs, signature.scholarId()).name(), signature.order(), nonBlank(signature.role()),
                signature.institutionIds())).toList();
        var institutions = core.signatures().stream().flatMap(signature -> signature.institutionIds().stream())
                .distinct().map(key -> institution(refs, key)).toList();
        var fields = facts.fieldIds().stream().map(key -> required(refs.fields(), key, "成果领域")).distinct().toList();
        var linked = facts.linked().stream().map(value -> summary(value, refs)).toList();
        var type = typeDetails(facts, refs, keywords, authorships);
        var sources = facts.sources().stream().filter(s -> PublicSourceUrl.isUsable(s.url())).map(s -> source(s, refs)).toList();
        var result = new Detail(summary(core, refs), (String) extension.get("abstract"), sources, type, authorships,
                institutions, fields, keywords, linked);
        return new VersionedDetail(result, core.head().version());
    }

    public Related related(String id) {
        var facts = store.detail(id);
        var source = new RelatedOutputRanker.Document(
                numericId(id),
                facts.core().head().title(),
                strings(facts.extension().get("keywords")),
                facts.fieldIds());
        var candidates = store.related(id);
        if (candidates.isEmpty()) {
            return new Related(List.of(), "publicTitleAndKeywords");
        }
        var byId = new LinkedHashMap<Long, Core>();
        var documents = new ArrayList<RelatedOutputRanker.Document>();
        for (var candidate : candidates) {
            long key = numericId(candidate.head().id());
            byId.putIfAbsent(key, candidate);
            documents.add(new RelatedOutputRanker.Document(key, candidate.head().title(), List.of(), List.of()));
        }
        var ranked = RANKER.rank(source, documents, RELATED_LIMIT);
        var picked = ranked.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        if (picked.isEmpty()) {
            return new Related(List.of(), "publicTitleAndKeywords");
        }
        var refs = picked.stream().anyMatch(candidate -> !candidate.signatures().isEmpty())
                ? referenceSource.load() : EMPTY_REFERENCES;
        return new Related(picked.stream().map(core -> summary(core, refs)).toList(), "publicTitleAndKeywords");
    }

    private static long numericId(String id) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            return id.hashCode();
        }
    }

    public Completeness completeness(String id) {
        var facts = store.sources(id);
        if (facts.isEmpty()) {
            return new Completeness(0, 0, List.of("sources"), rules);
        }
        var refs = referenceSource.load();
        var missing = new LinkedHashSet<String>();
        for (var source : facts) {
            if (!PublicSourceUrl.isUsable(source.url())) {
                missing.add("url");
            }
            if (nonBlank(refs.sourceLicenses().get(source.sourceId())) == null) {
                missing.add("license");
            }
            if (nonBlank(source.attribution()) == null) {
                missing.add("attribution");
            }
        }
        return new Completeness(facts.size(), facts.stream().map(SourceFact::sourceId).distinct().count(),
                List.copyOf(missing), rules);
    }

    public Supplement supplement(String id) {
        var facts = store.detail(id);
        var links = store.sources(id).stream().map(SourceFact::url).filter(PublicSourceUrl::isUsable).distinct()
                .map(url -> new Link("source", url)).toList();
        String abstractText = facts.extension().get("abstract") instanceof String text ? text : "";
        List<String> questions = new ArrayList<>();
        List<String> contributions = new ArrayList<>();
        var matcher = java.util.regex.Pattern.compile("[^。！？.!?]+[。！？.!?]?").matcher(abstractText);
        while (matcher.find()) {
            String sentence = matcher.group().trim();
            if (sentence.isEmpty()) {
                continue;
            }
            if (sentence.endsWith("?") || sentence.endsWith("？")) {
                if (questions.size() < 5) {
                    questions.add(sentence);
                }
            } else if (contributions.size() < 5) {
                contributions.add(sentence);
            }
        }
        boolean generated = !questions.isEmpty() || !contributions.isEmpty();
        return new Supplement(questions, contributions, links, generated);
    }

    private static Summary summary(Core core, References refs) {
        var head = core.head();
        Map<String, LinkedHashSet<String>> affiliations = new LinkedHashMap<>();
        for (var signature : core.signatures()) {
            var names = affiliations.computeIfAbsent(signature.scholarId(), key -> new LinkedHashSet<>());
            signature.institutionIds().forEach(key -> names.add(institution(refs, key).name()));
        }
        List<Author> authors = new ArrayList<>();
        affiliations.forEach((id, institutions) -> {
            var person = scholar(refs, id);
            authors.add(new Author(id, person.name(), List.copyOf(institutions), person.claimState()));
        });
        return new Summary(head.id(), head.type(), head.title(), List.copyOf(authors), head.relatedDate(), core.citations());
    }

    /** 专属 DATE 只与完整日历日对应；主表精度单独保留。 */
    private static Map<String, Object> typeDetails(Details facts, References refs, List<String> keywords,
                                                   List<Authorship> authorships) {
        var type = facts.core().head().type();
        var values = facts.extension();
        var detail = new LinkedHashMap<String, Object>();
        detail.put("type", type);
        switch (type) {
            case "paper" -> {
                detail.put("doi", values.get("doi"));
                detail.put("venue", values.get("venue"));
                detail.put("citationCount", facts.core().citations());
                detail.put("keywords", keywords);
            }
            case "patent" -> {
                detail.put("patentNumber", values.get("number"));
                detail.put("inventors", authorships.stream().map(Authorship::name).distinct().toList());
                detail.put("applicants", strings(values.get("applicants")));
                detail.put("applicationDate", RelatedDate.day((String) values.get("startDate")));
                detail.put("grantDate", RelatedDate.day((String) values.get("endDate")));
                detail.put("legalStatus", nonBlank((String) values.get("legalStatus")));
            }
            case "project" -> {
                detail.put("projectNumber", values.get("number"));
                var principalId = (String) values.get("principalId");
                detail.put("principal", principalId == null ? null : scholar(refs, principalId).name());
                detail.put("institution", institution(refs, (String) values.get("institutionId")));
                detail.put("category", nonBlank((String) values.get("category")));
                detail.put("startDate", RelatedDate.day((String) values.get("startDate")));
                detail.put("endDate", RelatedDate.day((String) values.get("endDate")));
            }
            case "award" -> {
                detail.put("awardName", values.get("name"));
                detail.put("level", nonBlank((String) values.get("level")));
                String year = facts.core().head().year();
                detail.put("awardYear", year == null ? null : Integer.valueOf(year));
                detail.put("recipients", facts.recipients());
                detail.put("institution", institution(refs, (String) values.get("institutionId")));
                detail.put("relatedOutputIds", facts.linked().stream().map(item -> item.head().id()).toList());
            }
            default -> throw new Unavailable("成果类型无效");
        }
        return detail;
    }

    private static Person scholar(References refs, String id) {
        var person = required(refs.scholars(), id, "成果署名学者");
        if (nonBlank(person.name()) == null
                || (!"claimed".equals(person.claimState()) && !"unclaimed".equals(person.claimState()))) {
            throw new Unavailable("成果署名学者投影不完整");
        }
        return person;
    }

    private static Institution institution(References refs, String id) {
        return id == null ? null : new Institution(id, required(refs.institutions(), id, "成果机构"));
    }

    private static <T> T required(Map<String, T> data, String id, String source) {
        var value = data.get(id);
        if (value == null) {
            throw new Unavailable(source + "投影不完整");
        }
        return value;
    }

    private static Source source(SourceFact facts, References refs) {
        String externalId = facts.externalId();
        return new Source(facts.sourceId(), facts.url(), facts.collectedAt(),
                externalId != null && externalId.matches("[A-Za-z0-9_-]{1,64}") ? externalId : null,
                nonBlank(refs.sourceLicenses().get(facts.sourceId())), nonBlank(facts.attribution()));
    }

    private static List<String> strings(Object value) {
        return value instanceof List<?> items
                ? items.stream().filter(String.class::isInstance).map(String.class::cast)
                    .filter(text -> !text.isBlank()).distinct().toList()
                : List.of();
    }

    private static String nonBlank(String value) {
        return value == null || value.isBlank() ? null : value;
    }

}
