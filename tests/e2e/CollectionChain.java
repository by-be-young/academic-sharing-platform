import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * C1-10 采集六态 + ETL + 检索链路 E2E（全部经网关 8080）。
 * 用法：java CollectionChain.java <phase> [args...]
 *   phase1                创建任务A→幂等重放→轮询SUCCESS→终态停止409→检索≥3
 *   phase2                创建任务B、C；对C发起停止（collector 已停，状态留 PENDING）
 *   inject <taskId> <eventType>  经 RabbitMQ HTTP API 注入 collector 回执
 *   phase3 <B> <C>        B 轮询 FAILED→重开→PENDING(attempt2)；C 轮询 STOPPED
 *   phase4 <A> <B>        B 轮询 SUCCESS(attempt2)；A 注入 stop 验证终态保护；检索≥6；审计
 */
public class CollectionChain {
    static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    static final String BASE = "http://127.0.0.1:8080";
    static final String MQ_API = "http://scholaris-rabbitmq:15672";
    static final String PWD = "C110-Synthetic-Review-2026";
    static int passed = 0;
    static String token;

    static HttpResponse<String> send(HttpRequest req) throws Exception {
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString());
    }

    static String pick(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    static String pickNum(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    static void check(boolean cond, String label, String detail) {
        if (!cond) {
            System.out.println("FAIL " + label + " :: " + detail);
            System.exit(1);
        }
        passed++;
        System.out.println("PASS " + label);
    }

    static HttpRequest.Builder req(String path) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(BASE + path)).header("Accept", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        return b;
    }

    static HttpResponse<String> json(String method, String path, String body, String idem) throws Exception {
        HttpRequest.Builder b = req(path).header("Content-Type", "application/json");
        if (idem != null) b.header("Idempotency-Key", idem);
        b.method(method, HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        return send(b.build());
    }

    static void login() throws Exception {
        HttpResponse<String> lr = json("POST", "/api/v1/auth/login",
                "{\"username\":\"c110-reviewer\",\"password\":\"" + PWD + "\"}", null);
        check(lr.statusCode() == 200, "reviewer login 200", lr.body());
        token = pick(lr.body(), "accessToken");
    }

    static String createTask(String idem) throws Exception {
        HttpResponse<String> resp = json("POST", "/api/v1/admin/collection/tasks",
                "{\"sourceCode\":\"openalex\"}", idem);
        check(resp.statusCode() == 202, "create task 202 (" + idem + ")", resp.statusCode() + " " + resp.body());
        String id = pick(resp.body(), "taskId");
        check(id != null && id.matches("\\d+"), "task id numeric", resp.body());
        return id;
    }

    static String taskStatus(String id) throws Exception {
        HttpResponse<String> resp = send(req("/api/v1/admin/collection/tasks/" + id).GET().build());
        check(resp.statusCode() == 200, "get task 200", resp.body());
        return pick(resp.body(), "status");
    }

    static String poll(String id, String target, int timeoutSeconds) throws Exception {
        Set<String> seen = new LinkedHashSet<>();
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            String status = taskStatus(id);
            seen.add(status);
            if (target.equals(status)) {
                System.out.println("OBSERVED " + id + " states=" + seen);
                return status;
            }
            if ("FAILED".equals(status) && !"FAILED".equals(target)) {
                System.out.println("OBSERVED " + id + " states=" + seen);
                return status;
            }
            Thread.sleep(700);
        }
        throw new IllegalStateException("poll timeout " + id + " target=" + target + " seen=" + seen);
    }

    static void inject(String taskId, String eventType) throws Exception {
        String eventId = "evt_inject_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String payload = switch (eventType) {
            case "collection.task.started" -> "{\"taskId\":\"" + taskId + "\",\"attempt\":1,\"taskVersion\":1,\"startedAt\":\"" + Instant.now() + "\"}";
            case "collection.task.failed" -> "{\"taskId\":\"" + taskId + "\",\"attempt\":1,\"taskVersion\":1,\"reasonCode\":\"synthetic_failure\",\"retryable\":true}";
            case "collection.task.stop.ack" -> "{\"taskId\":\"" + taskId + "\",\"attempt\":1,\"taskVersion\":2,\"operationId\":\"op-injected\",\"stoppedAt\":\"" + Instant.now() + "\"}";
            case "collection.task.stop" -> "{\"taskId\":\"" + taskId + "\",\"attempt\":1,\"taskVersion\":9,\"operationId\":\"op-terminal-check\"}";
            default -> throw new IllegalArgumentException(eventType);
        };
        String envelope = "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + eventType
                + "\",\"occurredAt\":\"" + Instant.now() + "\",\"producer\":\"collector\",\"traceId\":\"trace-inject-"
                + eventId.substring(11) + "\",\"version\":1,\"payload\":" + payload + "}";
        String body = "{\"properties\":{\"message_id\":\"" + eventId + "\",\"content_type\":\"application/json\",\"delivery_mode\":2},"
                + "\"routing_key\":\"" + eventType + "\",\"payload\":" + quote(envelope) + ",\"payload_encoding\":\"string\"}";
        String auth = Base64.getEncoder().encodeToString("asp:asp_mq_password".getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.newBuilder(URI.create(MQ_API + "/api/exchanges/%2F/scholaris.events/publish"))
                .header("Content-Type", "application/json").header("Authorization", "Basic " + auth)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        HttpResponse<String> resp = send(req);
        check(resp.statusCode() == 200 && resp.body().contains("\"routed\":true"),
                "inject " + eventType + " routed", resp.statusCode() + " " + resp.body());
    }

    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    static int searchTotal(String keyword) throws Exception {
        HttpResponse<String> resp = send(req("/api/v1/search/outputs?keyword="
                + java.net.URLEncoder.encode(keyword, StandardCharsets.UTF_8) + "&type=paper&size=20").GET().build());
        check(resp.statusCode() == 200, "search 200", resp.statusCode() + " " + resp.body());
        String total = pickNum(resp.body(), "total");
        check(total != null, "search total present", resp.body());
        return Integer.parseInt(total);
    }

    static int waitSearch(String keyword, int min, int timeoutSeconds) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        int total = 0;
        while (System.currentTimeMillis() < deadline) {
            total = searchTotal(keyword);
            if (total >= min) return total;
            Thread.sleep(1000);
        }
        return total;
    }

    public static void main(String[] args) throws Exception {
        String phase = args[0];
        login();
        switch (phase) {
            case "phase1" -> {
                String a = createTask("c110-task-idem-A");
                HttpResponse<String> replay = json("POST", "/api/v1/admin/collection/tasks",
                        "{\"sourceCode\":\"openalex\"}", "c110-task-idem-A");
                check(replay.statusCode() == 202 && a.equals(pick(replay.body(), "taskId")),
                        "create idempotent replay same task", replay.body());
                poll(a, "SUCCESS", 40);
                HttpResponse<String> detail = send(req("/api/v1/admin/collection/tasks/" + a).GET().build());
                check("complete".equals(pick(detail.body(), "resultStatus")), "resultStatus complete", detail.body());
                check("3".equals(pickNum(detail.body(), "fetched")), "fetched=3", detail.body());
                HttpResponse<String> stopTerminal = json("POST", "/api/v1/admin/collection/tasks/" + a + "/actions",
                        "{\"action\":\"stop\"}", null);
                check(stopTerminal.statusCode() == 409, "stop terminal task 409", stopTerminal.statusCode() + " " + stopTerminal.body());
                int total = waitSearch("合成成果", 3, 30);
                check(total >= 3, "search total >= 3 after ETL+projection", "total=" + total);
                System.out.println("TASK_A=" + a);
            }
            case "phase2" -> {
                String b = createTask("c110-task-idem-B");
                String c = createTask("c110-task-idem-C");
                HttpResponse<String> stopC = json("POST", "/api/v1/admin/collection/tasks/" + c + "/actions",
                        "{\"action\":\"stop\"}", null);
                check(stopC.statusCode() == 200, "stop accepted on PENDING", stopC.statusCode() + " " + stopC.body());
                System.out.println("TASK_B=" + b);
                System.out.println("TASK_C=" + c);
            }
            case "inject" -> inject(args[1], args[2]);
            case "phase3" -> {
                String b = args[1];
                String c = args[2];
                poll(b, "FAILED", 20);
                HttpResponse<String> reopen = json("POST", "/api/v1/admin/collection/tasks/" + b + "/actions",
                        "{\"action\":\"reopen\"}", null);
                check(reopen.statusCode() == 200 && "PENDING".equals(pick(reopen.body(), "status")),
                        "reopen FAILED -> PENDING", reopen.statusCode() + " " + reopen.body());
                check("2".equals(pickNum(reopen.body(), "attempt")), "reopen attempt=2", reopen.body());
                poll(c, "STOPPED", 20);
            }
            case "phase4" -> {
                String a = args[1];
                String b = args[2];
                poll(b, "SUCCESS", 40);
                HttpResponse<String> detailB = send(req("/api/v1/admin/collection/tasks/" + b).GET().build());
                check("2".equals(pickNum(detailB.body(), "attempt")), "task B success at attempt 2", detailB.body());
                inject(a, "collection.task.stop");
                Thread.sleep(3000);
                check("SUCCESS".equals(taskStatus(a)), "terminal protection: A stays SUCCESS after stop ack", a);
                int total = waitSearch("合成成果", 6, 30);
                check(total >= 6, "search total >= 6 (two tasks merged+projected)", "total=" + total);
                HttpResponse<String> audit = send(req("/api/v1/admin/audit").GET().build());
                check(audit.statusCode() == 200, "audit 200", audit.body());
                for (String action : new String[]{"collection.task.create", "collection.task.started",
                        "collection.task.finished", "collection.task.failed", "collection.task.reopen",
                        "collection.task.stopped"}) {
                    check(audit.body().contains(action), "audit contains " + action, "missing");
                }
            }
            default -> throw new IllegalArgumentException(phase);
        }
        System.out.println("RESULT: " + phase.toUpperCase() + "_PASS checks=" + passed);
    }
}