import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** C1-10 认领链路 E2E：登录→越权→材料→提交→幂等重放→我的申请→审核列表→批准。全部经网关。 */
public class ClaimChain {
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static final String BASE = "http://127.0.0.1:8080";
    static int passed = 0;

    static HttpResponse<String> send(HttpRequest req) throws Exception {
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString());
    }

    static String pick(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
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

    static HttpRequest.Builder req(String path, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(BASE + path)).header("Accept", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        return b;
    }

    static HttpResponse<String> json(String method, String path, String token, String body, String idem) throws Exception {
        HttpRequest.Builder b = req(path, token).header("Content-Type", "application/json");
        if (idem != null) b.header("Idempotency-Key", idem);
        b.method(method, HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        return send(b.build());
    }

    public static void main(String[] args) throws Exception {
        String scholarId = args.length > 0 ? args[0] : "900002";
        String idem = args.length > 1 ? args[1] : "c110-claim-idem-002";
        String applicant = args.length > 2 ? args[2] : "c110-applicant";
        String applicantId = args.length > 3 ? args[3] : "9000003";
        String pwd = "C110-Synthetic-Review-2026";
        HttpResponse<String> la = json("POST", "/api/v1/auth/login", null,
                "{\"username\":\"" + applicant + "\",\"password\":\"" + pwd + "\"}", null);
        check(la.statusCode() == 200, "applicant login 200", la.statusCode() + " " + la.body());
        String ta = pick(la.body(), "accessToken");

        HttpResponse<String> lr = json("POST", "/api/v1/auth/login", null,
                "{\"username\":\"c110-reviewer\",\"password\":\"" + pwd + "\"}", null);
        check(lr.statusCode() == 200, "reviewer login 200", lr.statusCode() + " " + lr.body());
        String tr = pick(lr.body(), "accessToken");

        HttpResponse<String> me = send(req("/api/v1/auth/me", ta).GET().build());
        check(me.statusCode() == 200 && me.body().contains(applicantId), "me returns applicant identity", me.body());

        HttpResponse<String> forbidden = send(req("/api/v1/admin/claims", ta).GET().build());
        check(forbidden.statusCode() == 403, "applicant admin list 403", forbidden.statusCode() + " " + forbidden.body());

        String boundary = "----c110boundary7ma4";
        byte[] pdf = ("%PDF-1.4\n% c110 synthetic evidence for integration test\n"
                + "1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n")
                .getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; "
                + "filename=\"c110-evidence.pdf\"\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        baos.write(pdf);
        baos.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> up = send(req("/api/v1/claim-evidence", ta)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray())).build());
        check(up.statusCode() == 201, "evidence upload 201", up.statusCode() + " " + up.body());
        String eid = pick(up.body(), "id");

        String submitBody = "{\"scholarId\":\"" + scholarId + "\",\"evidenceIds\":[\"" + eid + "\"],"
                + "\"applicantName\":\"C110 Applicant\",\"institution\":\"Synthetic University\","
                + "\"contactEmail\":\"c110-applicant@example.test\",\"statement\":\"Integration test claim\"}";
        HttpResponse<String> sub = json("POST", "/api/v1/claims", ta, submitBody, idem);
        check(sub.statusCode() == 201, "claim submit 201", sub.statusCode() + " " + sub.body());
        String claimId = pick(sub.body(), "id");
        check(sub.body().contains("pending_review"), "claim status pending_review", sub.body());

        HttpResponse<String> replay = json("POST", "/api/v1/claims", ta, submitBody, idem);
        check(replay.statusCode() == 200 && replay.body().contains("\"" + claimId + "\""),
                "idempotent replay 200 same claim", replay.statusCode() + " " + replay.body());

        HttpResponse<String> mine = send(req("/api/v1/claims/mine", ta).GET().build());
        check(mine.statusCode() == 200 && mine.body().contains(claimId), "mine contains claim", mine.body());

        HttpResponse<String> list = send(req("/api/v1/admin/claims?status=pending_review", tr).GET().build());
        check(list.statusCode() == 200 && list.body().contains(claimId), "reviewer list contains claim", list.body());

        HttpResponse<String> review = json("POST", "/api/v1/admin/claims/" + claimId + "/review", tr,
                "{\"decision\":\"approve\",\"version\":1,\"checkClear\":true,\"checkValid\":true,\"checkConsistent\":true}", null);
        check(review.statusCode() == 200 && review.body().contains("approved"), "review approve 200",
                review.statusCode() + " " + review.body());

        System.out.println("RESULT: CLAIM_CHAIN_PASS claimId=" + claimId + " evidenceId=" + eid + " checks=" + passed);
    }
}