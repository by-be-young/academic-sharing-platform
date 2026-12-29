package com.asp.auth.api;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.asp.auth.application.AuthService;
import com.asp.commons.security.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 五操作的 JSON 字段、安全 Cookie、Origin/CSRF 传递及撤销回执。 */
class AuthControllerTest {
    @Test void registerReturnsCreatedSession() throws Exception {
        AuthService auth = mock(AuthService.class);
        Identity identity = new Identity("2", "newsample", Set.of(), null);
        var created = new AuthService.Result("synthetic-access", "synthetic-refresh", "synthetic-csrf", identity);
        when(auth.register(eq("newsample"), eq("synthetic-register-pass"), anyString(), nullable(String.class)))
            .thenReturn(created);
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth, "synthetic-service-secret"))
            .setControllerAdvice(new AuthErrors()).build();
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"newsample\",\"password\":\"synthetic-register-pass\"}"))
            .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(cookie().httpOnly("refresh_token", true)).andExpect(cookie().secure("refresh_token", true))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andExpect(jsonPath("$.data.identity.username").value("newsample"))
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
    }

    @Test void fourOperationsRespectFrozenContract() throws Exception {
        AuthService auth = mock(AuthService.class);
        Identity identity = new Identity("1", "sample", Set.of(), null);
        var result = new AuthService.Result("synthetic-access", "synthetic-refresh", "synthetic-csrf", identity);
        when(auth.login(eq("sample"), eq("synthetic-password"), anyString(), nullable(String.class))).thenReturn(result);
        when(auth.refresh("synthetic-refresh", "synthetic-csrf", "https://example.test")).thenReturn(result);
        when(auth.identity("synthetic-access")).thenReturn(identity);
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth, "synthetic-service-secret"))
            .setControllerAdvice(new AuthErrors()).build();
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"sample\",\"password\":\"synthetic-password\"}"))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(cookie().httpOnly("refresh_token", true)).andExpect(cookie().secure("refresh_token", true))
            // 双提交 CSRF Cookie 前端可读，供页面重载后读取并填入 X-CSRF-Token。
            .andExpect(cookie().httpOnly("csrf_token", false)).andExpect(cookie().secure("csrf_token", true))
            .andExpect(cookie().value("csrf_token", "synthetic-csrf")).andExpect(cookie().path("csrf_token", "/"))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andExpect(jsonPath("$.data.identity.accountId").value("1"))
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
        mvc.perform(post("/api/v1/auth/refresh").cookie(new jakarta.servlet.http.Cookie("refresh_token", "synthetic-refresh"))
            .header("Origin", "https://example.test").header("X-CSRF-Token", "synthetic-csrf"))
            .andExpect(status().isOk())
            .andExpect(res -> {
                var cookies = res.getResponse().getHeaders("Set-Cookie");
                // 刷新轮换同时下发刷新 Cookie 与可读 CSRF Cookie，二者都只在同站发送。
                org.junit.jupiter.api.Assertions.assertEquals(2, cookies.size());
                org.junit.jupiter.api.Assertions.assertTrue(cookies.stream()
                    .allMatch(value -> value.contains("SameSite=Strict") && value.contains("Secure")));
                org.junit.jupiter.api.Assertions.assertTrue(cookies.stream()
                    .anyMatch(value -> value.startsWith("csrf_token=synthetic-csrf;") && !value.contains("HttpOnly")));
            });
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer synthetic-access"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value("sample"));
        mvc.perform(post("/api/v1/auth/logout").cookie(new jakarta.servlet.http.Cookie("refresh_token", "synthetic-refresh"))
            .header("Origin", "https://example.test").header("X-CSRF-Token", "synthetic-csrf"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.revoked").value(true))
            .andExpect(cookie().maxAge("refresh_token", 0))
            .andExpect(cookie().maxAge("csrf_token", 0)).andExpect(cookie().path("csrf_token", "/"));
        verify(auth).logout(eq("synthetic-refresh"), eq("synthetic-csrf"), eq("https://example.test"), nullable(String.class));
    }

    @Test void internalEndpointRequiresServiceCredential() throws Exception {
        AuthService auth = mock(AuthService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth, "synthetic-service-secret"))
            .setControllerAdvice(new AuthErrors()).build();
        mvc.perform(post("/internal/auth/verify").header("Authorization", "Bearer synthetic"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(auth);
    }
}
