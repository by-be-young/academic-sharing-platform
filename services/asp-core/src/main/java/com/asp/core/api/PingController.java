package com.asp.core.api;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 技术探针：确认 HTTP 服务可达，不代表数据库或业务链路就绪。 */
@RestController
public class PingController {
    /** 短路径用于直连，API 路径用于现有 Vite 代理的连通性检查。 */
    @GetMapping(value = {"/ping", "/api/v1/ping"}, produces = MediaType.TEXT_PLAIN_VALUE)
    public String ping() {
        return "pong";
    }
}
