package com.asp.stats.application;

import com.asp.stats.domain.Publication;
import com.asp.stats.domain.StatsView.Scope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;

/** 统计快照标识统一生成：43 位发布内容键 + 21 位查询范围摘要，四项分析复用同一空间。 */
public final class SnapshotIds {
    public static final String FORMAT = "[A-Za-z0-9_-]{64}";

    private SnapshotIds() {}

    public static String of(Publication publication, Scope scope, String type, int size) {
        String seed = List.of(publication.key(), publication.metricVersion(), scope,
                String.valueOf(type), size).toString();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            return publication.key() + Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
                    .substring(0, 21);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}