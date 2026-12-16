package com.asp.output.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 相关成果排序：只使用公开标题、关键词和领域字段，计算 TF-IDF 余弦相似度。
 * 中文按单字和相邻二元组切分，英文数字按连续词切分；同分按成果标识升序，冷启动不足两条时返回空列表。
 */
public final class RelatedOutputRanker {

    static final int MIN_RESULTS = 2;
    private static final double SMOOTHING = 1.0;

    public record Document(long id, String title, List<String> keywords, List<String> fields) {
    }

    private record Ranked(long id, double score) {
    }

    public List<Long> rank(Document source, List<Document> candidates, int limit) {
        if (source == null || candidates == null || candidates.isEmpty() || limit <= 0) {
            return List.of();
        }

        List<Document> documents = new ArrayList<>(candidates.size() + 1);
        documents.add(source);
        documents.addAll(candidates);

        List<Map<String, Integer>> termFrequencies = new ArrayList<>(documents.size());
        Map<String, Integer> documentFrequency = new HashMap<>();
        for (Document document : documents) {
            Map<String, Integer> frequencies = tokenize(document);
            termFrequencies.add(frequencies);
            for (String term : frequencies.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }

        int documentCount = documents.size();
        Map<String, Double> sourceVector = vector(termFrequencies.get(0), documentFrequency, documentCount);
        double sourceNorm = norm(sourceVector);
        if (sourceNorm == 0.0) {
            return List.of();
        }

        List<Ranked> ranked = new ArrayList<>();
        for (int i = 1; i < documents.size(); i++) {
            Document candidate = documents.get(i);
            if (candidate.id() == source.id()) {
                continue;
            }
            Map<String, Double> candidateVector = vector(termFrequencies.get(i), documentFrequency, documentCount);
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
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed().thenComparingLong(Ranked::id));
        return ranked.stream().limit(limit).map(Ranked::id).toList();
    }

    private static Map<String, Integer> tokenize(Document document) {
        Map<String, Integer> frequencies = new HashMap<>();
        String text = String.join(" ",
            safe(document.title()),
            String.join(" ", safeList(document.keywords())),
            String.join(" ", safeList(document.fields())));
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

    /** 中文使用相邻二元组，单字词保留单字，避免“学”这类单字造成虚假相关。 */
    private static void flushHan(StringBuilder han, Map<String, Integer> frequencies) {
        if (han.isEmpty()) {
            return;
        }
        String run = han.toString();
        if (run.length() == 1) {
            add(frequencies, run);
        } else {
            for (int i = 0; i + 1 < run.length(); i++) {
                add(frequencies, run.substring(i, i + 2));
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
            Map<String, Integer> documentFrequency, int documentCount) {
        Map<String, Double> values = new HashMap<>();
        for (Map.Entry<String, Integer> entry : frequencies.entrySet()) {
            int frequency = documentFrequency.getOrDefault(entry.getKey(), 0);
            double idf = Math.log((documentCount + SMOOTHING) / (frequency + SMOOTHING)) + 1.0;
            values.put(entry.getKey(), entry.getValue() * idf);
        }
        return values;
    }

    private static double norm(Map<String, Double> vector) {
        double sum = 0.0;
        for (double value : vector.values()) {
            sum += value * value;
        }
        return Math.sqrt(sum);
    }

    private static double dot(Map<String, Double> left, Map<String, Double> right) {
        Map<String, Double> smaller = left.size() <= right.size() ? left : right;
        Map<String, Double> larger = left.size() <= right.size() ? right : left;
        double sum = 0.0;
        for (Map.Entry<String, Double> entry : smaller.entrySet()) {
            Double other = larger.get(entry.getKey());
            if (other != null) {
                sum += entry.getValue() * other;
            }
        }
        return sum;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static List<String> safeList(List<String> values) {
        return values == null ? List.of() : values;
    }
}
