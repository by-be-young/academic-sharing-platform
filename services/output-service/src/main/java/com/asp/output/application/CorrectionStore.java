package com.asp.output.application;

import java.util.List;

/** 纠错受理持久化端口；实现方校验成果存在并原子写入受理单与审计。 */
public interface CorrectionStore {
    Receipt submit(String outputId, String accountId, String description, List<String> sources, String trace);

    record Receipt(String id, String status) {}
}