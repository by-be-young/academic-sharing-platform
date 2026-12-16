package com.asp.stats.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 统计计算所需的只读事实集合；一次请求内固定，保证同一响应内口径一致。 */
public record StatsDataset(List<OutputFact> outputs, List<Institution> institutions,
                           Map<Long, String> fieldCodes, Set<Long> claimedScholarIds,
                           Instant dataAsOf, boolean mock, boolean publishedSnapshot) {

    public StatsDataset {
        outputs = List.copyOf(outputs);
        institutions = List.copyOf(institutions);
        fieldCodes = Map.copyOf(fieldCodes);
        claimedScholarIds = Set.copyOf(claimedScholarIds);
    }

    public record OutputFact(long id, String type, Integer year, boolean simulated,
                             List<Authorship> authorships, List<Long> fieldIds) {
        public OutputFact {
            authorships = List.copyOf(authorships);
            fieldIds = List.copyOf(fieldIds);
        }
    }

    public record Authorship(long scholarId, String scholarName, Set<Long> institutionIds) {
        public Authorship {
            institutionIds = institutionIds == null ? Set.of() : Set.copyOf(institutionIds);
        }

        public Authorship(long scholarId, String scholarName, Long institutionId) {
            this(scholarId, scholarName, institutionId == null ? Set.of() : Set.of(institutionId));
        }
    }

    public record Institution(long id, String name) {}
}
