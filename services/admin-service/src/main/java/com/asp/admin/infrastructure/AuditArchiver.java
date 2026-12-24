package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每日按 UTC 归档到期审计，重跑不会重复归档。 */
@Component
public record AuditArchiver(AdminService service) {
    @Scheduled(cron = "0 0 2 * * *", zone = "UTC")
    public void archive() { service.archive(); }
}
