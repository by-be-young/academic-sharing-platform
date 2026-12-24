package com.asp.output.application;

import com.asp.commons.web.ApiException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 纠错意见只做受理，不直接修改成果事实。 */
@Service
public class CorrectionService {
    private final CorrectionStore store;

    public CorrectionService(CorrectionStore store) {
        this.store = store;
    }

    /** 校验请求并交由存储端在事务中持久化纠错单、审计及幂等回执。 */
    public CorrectionStore.Receipt submit(String outputId, String accountId, String description,
                                           List<String> sources, String trace, String idempotencyKey) {
        if (description == null || description.isBlank()) {
            throw new ApiException(400, "问题描述不能为空");
        }
        if (sources == null) {
            throw new ApiException(400, "sourceReferences 必须为数组");
        }
        for (String value : sources) {
            try {
                URI uri = URI.create(value);
                if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null) {
                    throw new ApiException(400, "来源引用必须为公开 http(s) 地址");
                }
            } catch (IllegalArgumentException failure) {
                throw new ApiException(400, "来源引用必须为合法 URL");
            }
        }
        if (sources.stream().map(value -> value.toLowerCase(Locale.ROOT)).distinct().count() != sources.size()) {
            throw new ApiException(400, "来源引用不得重复");
        }
        String normalizedDescription = description.trim();
        List<String> normalizedSources = List.copyOf(sources);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(400, "缺少 Idempotency-Key");
        }
        return store.submit(outputId, accountId, normalizedDescription, normalizedSources, trace, idempotencyKey);
    }
}
