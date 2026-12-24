package com.asp.admin.application;

import com.asp.admin.domain.Models.*;
import java.util.function.Function;

/** 基础设施端口；治理真实写入由 ETL merge 适配器提供，默认拒绝执行。 */
public final class AdminPorts {
    private AdminPorts() { }
    public interface Store {
        <T> T transact(Function<AdminState, T> work);
    }
    public interface Transport {
        boolean available();
        void publish(Object event);
    }
    public interface PermissionAudits {
        java.util.List<Audit> since(java.time.Instant cutoff);
    }
    public interface Governance {
        /** 返回当前影响快照；execute 必须与外部事实写入保持事务，骨架只支持隔离模型。 */
        Impact inspect(Item item, Change change);
    }
    public interface Writer extends Governance {
        Applied apply(Item item, Change change, Impact expected, String actor, String preview, String key, String trace);
    }
    public record Applied(String auditId, Impact impact) { }
    public record Impact(long outputs, long scholars, long search, java.util.List<String> ids,
                         Object before, Object after) { }
}
