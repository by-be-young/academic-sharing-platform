import com.asp.commons.http.ServiceHttpConfiguration;
import com.asp.commons.security.Permission;
import com.asp.commons.security.RequiresAccess;
import com.asp.commons.security.ServiceAccessInterceptor;
import com.asp.commons.security.ServiceAuthorizationConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 隔离验收上游，回显网关注入的身份，并加载真实的服务端授权拦截器。 */
@SpringBootConfiguration
@EnableAutoConfiguration
@Import({ServiceHttpConfiguration.class, ServiceAuthorizationConfiguration.class, IdentityEcho.Routes.class})
public class IdentityEcho {
    public static void main(String[] args) {
        SpringApplication.run(IdentityEcho.class, args);
    }

    @RestController
    static class Routes {
        /** 合成对象的路径标识同时代表其归属账号。 */
        @GetMapping("/fixture/owned/{ownerId}")
        @RequiresAccess(Permission.GOVERNANCE)
        Map<String, String> owned(@PathVariable("ownerId") String ownerId, HttpServletRequest request) {
            ServiceAccessInterceptor.requireObject(request, caller -> ownerId.equals(caller.accountId()));
            return Map.of("object", "fixture-private");
        }

        /** 仅回显测试所需头部，验证网关身份来源。 */
        @RequestMapping("/**")
        ResponseEntity<String> echo(HttpServletRequest request) {
            HttpHeaders headers = new HttpHeaders();
            for (String name : new String[]{"X-User-Id", "X-User-Roles", "X-User-Permissions", "X-Forwarded-User"}) {
                String value = request.getHeader(name);
                if (value != null) {
                    headers.set("Echo-" + name, value);
                }
            }
            return ResponseEntity.ok().headers(headers).body("fixture");
        }
    }
}
