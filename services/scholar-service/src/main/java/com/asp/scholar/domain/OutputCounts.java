package com.asp.scholar.domain;

/** 门户四类成果计数，只统计可公开且未归并、未删除的成果。 */
public record OutputCounts(int paper, int patent, int project, int award) {
    public static OutputCounts empty() {
        return new OutputCounts(0, 0, 0, 0);
    }
}
