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
    public interface Governance {
        /** 返回当前影响快照；写入通过 Writer 交由 merge 事务执行。 */
        Impact inspect(Item item, Change change);
    }
    /** 远端事实事务按预览和执行键重放，管理端只提交已核对的回执。 */
    public interface Writer extends Governance {
        Receipt apply(Item item, AdminState.SavedPreview saved, String key, String trace);
    }
    public record Receipt(Impact impact, String auditId, int difference) {}
    public record Impact(long outputs, long scholars, long search, java.util.List<String> ids,
                         Object before, Object after) { }
}
