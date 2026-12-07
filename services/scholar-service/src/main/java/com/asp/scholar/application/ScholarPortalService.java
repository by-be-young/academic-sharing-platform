package com.asp.scholar.application;

import com.asp.commons.web.ApiException;
import com.asp.scholar.domain.OutputCounts;
import com.asp.scholar.domain.PanelState;
import com.asp.scholar.domain.ScholarPortal;
import com.asp.scholar.domain.ScholarProfile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;

/**
 * 门户读用例：基础档案取不到返回 404；研究领域与成果计数各自独立降级。
 * 板块超过新鲜度阈值标记 stale，读取失败标记 unavailable 并把值置 null，不伪装空列表或零。
 */
public class ScholarPortalService {

    /** 契约未定义门户版本列，写接口在 C1-08 落地后由门户版本维护；当前为只读基线值。 */
    static final long READ_MODEL_VERSION = 1L;

    private final ScholarReadPort port;
    private final Clock clock;
    private final Duration staleAfter;

    public ScholarPortalService(ScholarReadPort port, Clock clock, Duration staleAfter) {
        this.port = port;
        this.clock = clock;
        this.staleAfter = staleAfter;
    }

    public ScholarPortal read(String scholarId) {
        ScholarProfile profile = port.profile(scholarId)
            .orElseThrow(() -> ApiException.notFound("Scholar not found"));

        Panel<List<String>> fields = panel(() -> port.researchFields(scholarId));
        Panel<OutputCounts> counts = panel(() -> port.outputCounts(scholarId));

        return new ScholarPortal(
            profile,
            fields.value(),
            counts.value(),
            new ScholarPortal.PortalPanels(fields.status(), counts.status()),
            READ_MODEL_VERSION);
    }

    private <T> Panel<T> panel(Supplier<Dated<T>> loader) {
        try {
            Dated<T> dated = loader.get();
            Instant asOf = dated.asOf() == null ? clock.instant() : dated.asOf();
            boolean expired = Duration.between(asOf, clock.instant()).compareTo(staleAfter) > 0;
            return new Panel<>(dated.value(), expired ? PanelState.stale(asOf) : PanelState.ready(asOf));
        } catch (RuntimeException failure) {
            // 单板块失败只降级该板块；具体异常不外泄，避免暴露维护信息。
            return new Panel<>(null, PanelState.unavailable());
        }
    }

    private record Panel<T>(T value, PanelState status) {
    }
}
