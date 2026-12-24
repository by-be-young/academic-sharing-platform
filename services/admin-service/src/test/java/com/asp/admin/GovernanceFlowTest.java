package com.asp.admin;

import com.asp.admin.application.*;
import com.asp.admin.application.AdminState.ItemEntry;
import com.asp.admin.domain.Models.*;
import com.asp.admin.domain.AdminProblem;
import com.asp.admin.infrastructure.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

class GovernanceFlowTest extends AdminTestBase {
    private final String python = System.getenv("ASP_TEST_PYTHON");
    private JsonNode facts() throws Exception {
        var p = new ProcessBuilder(python, "-X", "utf8", "../../tests/etl/test_governance_command.py",
                temp.resolve("facts.sqlite").toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        assertEquals(0, p.waitFor());
        return json.readTree(p.getInputStream());
    }

    @Test @EnabledIfEnvironmentVariable(named="ASP_TEST_PYTHON", matches=".+")
    void mergeFromJava() throws Exception {
        var writer = new MergeGovernance(python, Path.of("../../data-plane"), json, temp.resolve("facts.sqlite"));
        var app = new AdminService(store, null, writer, false, json, clock);
        var actor = new Actor("9", Set.of(Permission.GOVERN));
        store.transact(s -> {
            for (int id : List.of(20, 21)) {
                var item = new Item("" + id, "duplicate", "pending", "" + (id-10), 2,
                        new Evidence("snapshot","snapshot-10","合成依据"));
                s.items.put(item.id(), new ItemEntry(item, Set.of("9"), now));
            }
            return null;
        });
        var before = facts();
        var preview = app.preview(actor, "20", new Change(2,"merge","同一成果","11"), "preview");
        var after = facts();
        assertEquals(before, after);
        var request = new Execute(preview.data().previewId(), 2);
        int denied = assertThrows(AdminProblem.class, () -> app.execute(outsider,"20",request,"x","deny")).status();
        int stale = assertThrows(AdminProblem.class, () -> app.execute(actor,"20",
                new Execute(request.previewId(),1),"y","stale")).status();
        var executed = app.execute(actor,"20",request,"z","apply");
        assertEquals(executed, app.execute(actor,"20",request,"z","retry"));
        int duplicate = assertThrows(AdminProblem.class, () -> app.execute(actor,"20",request,"new","again")).status();
        assertEquals(List.of(403,409,409),List.of(denied,stale,duplicate));
        var actual = facts();
        assertEquals(11, actual.get("merged_into").asInt());
        assertEquals(4, actual.get("version").asInt());
        var audit = app.audits(actor,new AuditFilter("apply",null,null,null,null,null,null),1,10);
        assertEquals("difference=0", audit.items().getFirst().detail());
        assertEquals(executed.data().auditId(), audit.items().getFirst().id());
        System.out.println("C207 preview version=" + before.get("version") + " -> " + after.get("version"));
        System.out.println("C207 execute version=" + actual.get("version") + " merged_into=" + actual.get("merged_into")
                + " " + audit.items().getFirst().detail());
        System.out.println("C207 stale=" + stale + " duplicate=" + duplicate + " forbidden=" + denied);
        var dir = Files.createDirectories(Path.of("target/c207"));
        for (var entry : Map.of("09-preview",preview,"09-execute",executed,"10-audit",new Reply<>(audit,"query")).entrySet()) {
            var reply = entry.getValue();
            json.writerWithDefaultPrettyPrinter().writeValue(dir.resolve(entry.getKey()+".json").toFile(),
                    Map.of("code",0,"message","ok","traceId",reply.traceId(),"data",reply.data()));
        }
    }

    @Test void archiveBoundaryAndRestart() throws Exception {
        preview();
        var filter = new AuditFilter(null,null,null,null,null,null,null);
        var shortPeriod = new AdminService(store,null,null,false,json,Clock.offset(clock,Duration.ofDays(30)),30);
        assertEquals(1, service.audits(admin,filter,1,10).total());
        assertEquals(0, shortPeriod.audits(admin,filter,1,10).total());
        var standard = new AdminService(store,null,null,false,json,Clock.offset(clock,Duration.ofDays(180)));
        int count = standard.archive();
        assertEquals(1,count);
        assertEquals(0,standard.archive());
        store.close();
        store = new FileStore(temp.resolve("state.json"),json);
        int saved = store.transact(s -> s.archivedAudits.size());
        assertEquals(1,saved);
        var custom = new AdminService(store,null,null,false,json,clock,30);
        store.transact(s -> custom.audit(s,admin,"test","governance","gov-1",Map.of("password","private"),null,"success","test"));
        var early = new AdminService(store,null,null,false,json,Clock.offset(clock,Duration.ofDays(30)),30);
        assertEquals(1,early.archive());
        assertFalse(Files.readString(temp.resolve("state.json")).contains("private"));
        System.out.println("C207 retention=180/30 days masked=true archived=" + count + " after restart=" + saved);
    }
}
