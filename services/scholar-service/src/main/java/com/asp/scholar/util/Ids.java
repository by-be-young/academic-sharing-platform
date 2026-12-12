package com.asp.scholar.util;

import java.util.concurrent.atomic.AtomicLong;

/** 简易数值 ID 生成（演示用）；生产接雪花 ID。 */
public final class Ids {

    private static final AtomicLong SEQ = new AtomicLong(System.currentTimeMillis() * 1000);

    private Ids() {
    }

    public static long next() {
        return SEQ.incrementAndGet();
    }
}
