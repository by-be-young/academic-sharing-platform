package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminService;
import com.asp.admin.application.ReceiptAdapter;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.file.*;

/** 确认顺序为消费事务提交后 ACK；永久坏消息交部署的死信路由，依赖故障保留重试。 */
@Component
@EnableScheduling
public final class MessagePump {
    private static final Logger LOG = LoggerFactory.getLogger(MessagePump.class);
    private final AdminService service;
    private final ReceiptAdapter receipts;
    private final MessageTransport transport;
    private final ObjectMapper json;
    private final Environment env;
    public MessagePump(AdminService service, ReceiptAdapter receipts, MessageTransport transport, ObjectMapper json, Environment env) {
        this.service = service; this.receipts = receipts; this.transport = transport; this.json = json; this.env = env;
    }
    @Scheduled(fixedDelayString = "${ASP_ADMIN_POLL_MS:1000}")
    public void tick() {
        try {
            if (transport.mode().equals("disabled")) return;
            service.publishPending();
            if (transport.mode().equals("rabbit")) {
                try (var connection = transport.connect(); var channel = connection.createChannel()) {
                    String queue = env.getRequiredProperty("ASP_ADMIN_MQ_RECEIPTS_QUEUE");
                    for (int i = 0; i < 50; i++) {
                        var delivery = channel.basicGet(queue, false);
                        if (delivery == null) break;
                        try {
                            receipts.accept(json.readTree(delivery.getBody()));
                            channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
                        } catch (AdminProblem e) {
                            channel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, e.status() >= 500);
                        } catch (java.io.IOException | java.time.DateTimeException e) {
                            channel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, false);
                        }
                    }
                }
            } else {
                String input = env.getProperty("ASP_ADMIN_RECEIPTS_FILE");
                if (input != null && Files.exists(Path.of(input))) {
                    for (String line : Files.readAllLines(Path.of(input))) if (!line.isBlank()) receipts.accept(json.readTree(line));
                }
            }
        } catch (Exception e) {
            // 不记录事件体、连接 URI 或原始异常；Outbox/输入保持原样供恢复。
            LOG.warn("管理消息处理未完成，输入与未确认 Outbox 保留");
        }
    }
}
