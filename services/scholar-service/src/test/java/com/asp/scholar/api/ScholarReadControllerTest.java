package com.asp.scholar.api;

import static com.asp.scholar.domain.ScholarPortal.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ReadScholarPortal;
import com.asp.scholar.application.ReadScholarPortal.Profiles;
import com.asp.scholar.application.ReadScholarPortal.PublishedOutputs;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 验证公开合作者接口的响应数组、分页快照头和资源/参数错误状态。 */
class ScholarReadControllerTest {
    @Test
    void returnsCoauthorCardsAndPaginationHeaders() {
        var controller = new ScholarReadController(read(), identity());
        var response = controller.coauthors("1", null, 2, 20, request());

        assertEquals(200, response.getStatusCode().value());
        assertEquals("snapshot-2", response.getHeaders().getFirst("X-Snapshot-Id"));
        assertEquals("2", response.getHeaders().getFirst("X-Page"));
        assertEquals("20", response.getHeaders().getFirst("X-Page-Size"));
        assertEquals("1", response.getHeaders().getFirst("X-Total-Count"));
        var body = response.getBody();
        assertEquals(0, body.code());
        assertEquals(List.of(new Author("2", "合作者", List.of("甲校"), "claimed")), body.data());
    }

    @Test
    void mapsMissingAndInvalidReadFailuresToContractStatuses() {
        var controller = new ScholarReadController(read(), identity());
        assertEquals(404, controller.failure(new Missing(), request()).getStatusCode().value());
        assertEquals(400, controller.failure(new Invalid(), request()).getStatusCode().value());
    }

    private static ReadScholarPortal read() {
        Profiles profiles = new Profiles() {
            @Override public Optional<Profile> find(String id) {
                return id.equals("1") ? Optional.of(new Profile(
                        new Scholar("1", "目标学者", List.of("甲校"), "claimed", null), 1, false, null, null))
                        : Optional.empty();
            }
            @Override public List<String> fields(Profile profile) { return List.of(); }
            @Override public List<MissingItem> outputMaintenance(Profile profile) { return List.of(); }
            @Override public Map<String, String> claimStates(Set<String> ids) { return Map.of(); }
        };
        PublishedOutputs outputs = new PublishedOutputs() {
            @Override public PanelData<Map<String, Long>> counts(String id) {
                return new PanelData<>(Map.of(), Instant.EPOCH);
            }
            @Override public OutputPage page(String id, String type, int page, int size) {
                return new OutputPage(List.of(), 0);
            }
            @Override public CoauthorPage coauthors(String id, String snapshotId, int page, int size) {
                return new CoauthorPage(List.of(new Author("2", "合作者", List.of("甲校"), "claimed")),
                        1, page, size, "snapshot-2");
            }
        };
        return new ReadScholarPortal(profiles, outputs);
    }

    private static Identity identity() {
        return authorization -> null;
    }

    private static HttpServletRequest request() {
        return (HttpServletRequest) Proxy.newProxyInstance(
                ScholarReadControllerTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeader", "getAttribute" -> null;
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0F;
        if (type == double.class) return 0D;
        return '\0';
    }
}
