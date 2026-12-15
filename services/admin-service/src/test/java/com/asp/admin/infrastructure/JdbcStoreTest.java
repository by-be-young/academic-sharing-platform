package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminState;
import com.asp.admin.domain.Models.Audit;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 关系库快照：两个实例共享一行，写入串行且状态可回读。 */
class JdbcStoreTest {
    private static Audit audit(String id) {
        return new Audit(id, "trace-" + id, "account", "1", "admin.test", "item", "i-" + id,
                null, null, null, "success", null);
    }

    @Test
    void sharesStateAcrossInstances() {
        String url = "jdbc:h2:mem:adm-state;MODE=MySQL;DB_CLOSE_DELAY=-1";
        var json = new ObjectMapper();
        var first = new JdbcStore(url, "sa", "", json);
        var second = new JdbcStore(url, "sa", "", json);

        first.transact(state -> {
            state.audits.add(audit("a1"));
            return null;
        });
        int afterFirst = second.transact(state -> state.audits.size());
        assertEquals(1, afterFirst);

        second.transact(state -> {
            state.audits.add(audit("a2"));
            return null;
        });
        int afterSecond = first.transact(state -> state.audits.size());
        assertEquals(2, afterSecond);
    }

    @Test
    void rollsBackFailedTransaction() {
        String url = "jdbc:h2:mem:adm-rollback;MODE=MySQL;DB_CLOSE_DELAY=-1";
        var store = new JdbcStore(url, "sa", "", new ObjectMapper());
        assertThrows(IllegalStateException.class, () -> store.transact(state -> {
            state.audits.add(audit("a1"));
            throw new IllegalStateException("boom");
        }));
        int restored = store.transact(state -> state.audits.size());
        assertEquals(0, restored);
    }
}