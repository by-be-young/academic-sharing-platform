package com.asp.output.application;

import java.util.List;

/** 纠错受理持久化端口；实现方校验成果存在并原子写入受理单与审计。 */
public interface CorrectionStore {
    Receipt submit(String outputId, String accountId, String description, List<String> sources,
                   String trace, String idempotencyKey);

    record Receipt(String id, String status) {}

    /** 相同主体、资源、操作和幂等键被不同载荷重用。 */
    final class IdempotencyConflict extends RuntimeException {
        public IdempotencyConflict() {
            super("同幂等键载荷不同");
        }
    }
}
