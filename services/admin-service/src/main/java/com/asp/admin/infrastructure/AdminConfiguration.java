package com.asp.admin.infrastructure;

import com.asp.admin.application.*;
import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.nio.file.*;
import java.time.Clock;
import java.util.List;

/** 配置 merge 命令后启用事实治理，隔离模式供合成样例联调。 */
@Configuration
public class AdminConfiguration {
    @Bean public Store adminStore(ObjectMapper mapper, Environment env) throws Exception {
        mapper.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        String jdbc = env.getProperty("ASP_ADMIN_JDBC_URL");
        Store store = jdbc == null || jdbc.isBlank()
                ? new FileStore(Path.of(env.getProperty("ASP_ADMIN_STATE", "build/admin/state.json")), mapper)
                : new JdbcStore(jdbc, env.getProperty("ASP_ADMIN_JDBC_USER", ""),
                        env.getProperty("ASP_ADMIN_JDBC_PASSWORD", ""), mapper);
        String fixture = env.getProperty("ASP_ADMIN_FIXTURE");
        if (fixture != null) {
            var seed = mapper.readValue(Path.of(fixture).toFile(), AdminState.class);
            store.transact(s -> { if (s.sources.isEmpty() && s.items.isEmpty()) { s.sources.putAll(seed.sources); s.items.putAll(seed.items); } return null; });
        }
        return store;
    }
    @Bean public IdentityClient identityClient(Environment env) {
        var factory = new SimpleClientHttpRequestFactory(); factory.setConnectTimeout(2000); factory.setReadTimeout(2000);
        return new IdentityClient(RestClient.builder().baseUrl(env.getProperty("ASP_AUTH_BASE_URL", "http://127.0.0.1:8081"))
                .requestFactory(factory).build());
    }
    @Bean public Governance governance(Environment env, ObjectMapper mapper) {
        String python = env.getProperty("ASP_GOV_PYTHON");
        if (python != null && !python.isBlank()) {
            return new MergeGovernance(python, Path.of(env.getRequiredProperty("ASP_DATA_PLANE")), mapper);
        }
        boolean isolated = env.getProperty("ASP_ADMIN_ISOLATED_GOVERNANCE", Boolean.class, false);
        return (item, change) -> {
            if (!isolated) throw new AdminProblem(50301, "治理事实读写入口尚未连接");
            // 合成管理状态模型，影响数明确为零，不声称产生任何成果变更或索引事件。
            return new Impact(0, 0, 0, List.of(item.objectId()), java.util.Map.of("status", item.status(), "version", item.version()),
                    java.util.Map.of("status", "applied", "version", item.version() + 1));
        };
    }
    @Bean public AdminService adminService(Store store, Transport transport, Governance governance, ObjectMapper mapper,
                                           Environment env, PermissionAudits permissionAudits) {
        var masked = java.util.Arrays.stream(env.getProperty("ASP_ADMIN_MASK_FIELDS", "").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(java.util.stream.Collectors.toSet());
        int days = env.getProperty("ASP_ADMIN_AUDIT_DAYS", Integer.class,
                env.getProperty("ASP_AUDIT_RETENTION_DAYS", Integer.class, 180));
        return new AdminService(store, transport, governance, env.getProperty("ASP_ADMIN_ISOLATED_GOVERNANCE", Boolean.class, false), mapper, Clock.systemUTC(),
                days, masked, permissionAudits);
    }
    @Bean public ReceiptAdapter receipts(Store store, ObjectMapper mapper, AdminService service) { return new ReceiptAdapter(store, mapper, service); }
}
