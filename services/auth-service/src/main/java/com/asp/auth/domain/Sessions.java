package com.asp.auth.domain;

/** 会话存储只接收刷新和 CSRF 的摘要，轮换必须原子执行；限流按账号与来源分别计算，来源不因单个账号失败连坐。 */
public interface Sessions {
    record Session(String accountId, long tokenVersion, long absoluteExpiry, String currentHash, String csrfHash) {}
    record Rotation(String sessionId, Session session) {}
    void create(String sessionId, Session session, long now);
    Rotation rotate(String oldHash, String csrfHash, String newHash, String newCsrfHash, long now, boolean logout);
    Session active(String sessionId, long now);
    void revoke(String sessionId);
    long retryAfter(String accountKey, String sourceKey, int maximum, int sourceMaximum);
    void failed(String accountKey, String sourceKey, long windowSeconds);
    void succeeded(String accountKey);
}
