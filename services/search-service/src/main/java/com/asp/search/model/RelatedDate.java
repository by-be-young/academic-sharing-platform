package com.asp.search.model;

/** 契约 common.openapi.yaml#RelatedDate：value + precision（day/month/year）。 */
public record RelatedDate(String value, String precision) {
}
