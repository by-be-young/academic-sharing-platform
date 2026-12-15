package com.asp.search.model;

import java.util.List;

/** 契约 common.openapi.yaml#ScholarCard 的检索侧投影（字段名与契约一致）。 */
public record AuthorCard(String id, String name, List<String> institutionNames, String claimState) {

    public AuthorCard {
        institutionNames = institutionNames == null ? List.of() : List.copyOf(institutionNames);
    }
}
