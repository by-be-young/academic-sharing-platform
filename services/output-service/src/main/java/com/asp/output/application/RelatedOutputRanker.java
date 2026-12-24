package com.asp.output.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.math.BigInteger;

/**
 * 依据公开标题、关键词和领域计算 TF-IDF 余弦相似度。
 * 中文使用相邻二元组，拉丁字母与数字按连续词切分；结果同分按成果数字标识稳定排序。
 */
public final class RelatedOutputRanker {
    static final int MIN_RESULTS = 2;
    private static final double SMOOTHING = 1.0;

    public record Document(BigInteger id, String title, List<String> keywords, List<String> fields) {
        public Document {
            keywords = keywords == null ? List.of() : List.copyOf(keywords);
            fields = fields == null ? List.of() : List.copyOf(fields);
        }
    }

    private record Ranked(BigInteger id, double score) {}

    /** 返回最多 limit 个正相似候选；结果不足两项时以空列表表示 no_related。 */
    public List<BigInteger> rank(Document source, List<Document> candidates, int limit) {
        if (source == null || candidates == null || candidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<Document> documents = new ArrayList<>(candidates.size() + 1);
        documents.add(source);
        documents.addAll(candidates);
        List<Map<String, Integer>> frequencies = new ArrayList<>(documents.size());
        Map<String, Integer> documentFrequency = new HashMap<>();
        for (Document document : documents) {
            Map<String, Integer> terms = tokenize(document);
            frequencies.add(terms);
            terms.keySet().forEach(term -> documentFrequency.merge(term, 1, Integer::sum));
        }

        int documentCount = documents.size();
        Map<String, Double> sourceVector = vector(frequencies.getFirst(), documentFrequency, documentCount);
        double sourceNorm = norm(sourceVector);
        if (sourceNorm == 0.0) {
            return List.of();
        }
        List<Ranked> ranked = new ArrayList<>();
        for (int index = 1; index < documents.size(); index++) {
            Document candidate = documents.get(index);
            if (candidate.id().equals(source.id())) {
                continue;
            }
            Map<String, Double> candidateVector = vector(frequencies.get(index), documentFrequency, documentCount);
            double candidateNorm = norm(candidateVector);
            if (candidateNorm == 0.0) {
                continue;
            }
            double score = dot(sourceVector, candidateVector) / (sourceNorm * candidateNorm);
            if (score > 0.0) {
            ranked.add(new Ranked(candidate.id(), score));
            }
        }
        if (ranked.size() < MIN_RESULTS) {
            return List.of();
        }
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed().thenComparing(Ranked::id));
        return ranked.stream().limit(limit).map(Ranked::id).toList();
    }

    private static Map<String, Integer> tokenize(Document document) {
        Map<String, Integer> frequencies = new HashMap<>();
        String text = String.join(" ", safe(document.title()), String.join(" ", safe(document.keywords())),
                String.join(" ", safe(document.fields())));
        collect(text.toLowerCase(Locale.ROOT), frequencies);
        return frequencies;
    }

    private static void collect(String text, Map<String, Integer> frequencies) {
        StringBuilder word = new StringBuilder();
        StringBuilder han = new StringBuilder();
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) {
                flush(word, frequencies);
                han.appendCodePoint(codePoint);
            } else if (Character.isLetterOrDigit(codePoint)) {
                flushHan(han, frequencies);
                word.appendCodePoint(codePoint);
            } else {
                flush(word, frequencies);
                flushHan(han, frequencies);
            }
        }
        flush(word, frequencies);
        flushHan(han, frequencies);
    }

    private static void flushHan(StringBuilder han, Map<String, Integer> frequencies) {
        if (han.isEmpty()) {
            return;
        }
        String run = han.toString();
        if (run.length() == 1) {
            add(frequencies, run);
        } else {
            for (int index = 0; index + 1 < run.length(); index++) {
                add(frequencies, run.substring(index, index + 2));
            }
        }
        han.setLength(0);
    }

    private static void flush(StringBuilder word, Map<String, Integer> frequencies) {
        if (!word.isEmpty()) {
            add(frequencies, word.toString());
            word.setLength(0);
        }
    }

    private static void add(Map<String, Integer> frequencies, String term) {
        if (!term.isEmpty()) {
            frequencies.merge(term, 1, Integer::sum);
        }
    }

    private static Map<String, Double> vector(Map<String, Integer> frequencies,
                                               Map<String, Integer> documentFrequency,
                                               int documentCount) {
        Map<String, Double> values = new HashMap<>();
        frequencies.forEach((term, count) -> {
            int frequency = documentFrequency.getOrDefault(term, 0);
            double idf = Math.log((documentCount + SMOOTHING) / (frequency + SMOOTHING)) + 1.0;
            values.put(term, count * idf);
        });
        return values;
    }

    private static double norm(Map<String, Double> vector) {
        return Math.sqrt(vector.values().stream().mapToDouble(value -> value * value).sum());
    }

    private static double dot(Map<String, Double> left, Map<String, Double> right) {
        Map<String, Double> smaller = left.size() <= right.size() ? left : right;
        Map<String, Double> larger = left.size() <= right.size() ? right : left;
        return smaller.entrySet().stream().mapToDouble(entry ->
                entry.getValue() * larger.getOrDefault(entry.getKey(), 0.0)).sum();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static List<String> safe(List<String> values) {
        return values == null ? List.of() : values;
    }
}
