package com.asp.admin.config;

import com.asp.admin.application.AdminService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * collector 回执消费（asp.admin.mq.enabled=true 启用）。
 *
 * <p>拓扑与 data-plane/commons/mq.py 一致：topic 交换机 scholaris.events，
 * routing key = eventType；队列 admin.collection 挂死信 scholaris.events.dlx。
 * 处理失败指数退避重试至多 5 次，耗尽拒绝进死信（AsyncAPI x-delivery-policy）。
 */
@Configuration
@ConditionalOnProperty(name = "asp.admin.mq.enabled", havingValue = "true")
public class AdminMqConfig {

    public static final String EXCHANGE = "scholaris.events";
    public static final String DLX = "scholaris.events.dlx";
    public static final String QUEUE = "admin.collection";

    @Bean
    public TopicExchange scholarisEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange scholarisDlxExchange() {
        return new TopicExchange(DLX, true, false);
    }

    @Bean
    public Queue adminCollectionQueue() {
        return QueueBuilder.durable(QUEUE)
                .deadLetterExchange(DLX)
                .deadLetterRoutingKey(QUEUE + ".dead")
                .build();
    }

    @Bean
    public Queue adminCollectionDlq() {
        return QueueBuilder.durable(QUEUE + ".dlq").build();
    }

    @Bean
    public Binding adminDlqBinding() {
        return BindingBuilder.bind(adminCollectionDlq()).to(scholarisDlxExchange()).with(QUEUE + ".dead");
    }

    @Bean
    public Binding adminStartedBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.task.started");
    }

    @Bean
    public Binding adminProgressBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.task.progress");
    }

    @Bean
    public Binding adminFinishedBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.task.finished");
    }

    @Bean
    public Binding adminFailedBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.task.failed");
    }

    @Bean
    public Binding adminShardBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.shard.reported");
    }

    @Bean
    public Binding adminStopAckBinding() {
        return BindingBuilder.bind(adminCollectionQueue()).to(scholarisEventsExchange()).with("collection.task.stop.ack");
    }

    @Bean
    public AdminEventListener adminEventListener(AdminService admin, ObjectMapper json) {
        return new AdminEventListener(admin, json);
    }

    /** 消费 collector 事件并推进持久化六态。 */
    public static class AdminEventListener {
        private final AdminService admin;
        private final ObjectMapper json;

        public AdminEventListener(AdminService admin, ObjectMapper json) {
            this.admin = admin;
            this.json = json;
        }

        @RabbitListener(queues = QUEUE)
        @SuppressWarnings("unchecked")
        public void onMessage(String body) {
            Map<String, Object> envelope;
            try {
                envelope = json.readValue(body, Map.class);
            } catch (Exception e) {
                throw new AmqpRejectAndDontRequeueException("无法解析的事件信封", e);
            }
            RuntimeException last = null;
            for (int attempt = 1; attempt <= 5; attempt++) {
                try {
                    admin.applyCollectorEvent(envelope);
                    return;
                } catch (RuntimeException e) {
                    last = e;
                    try {
                        Thread.sleep(Math.min(100L * (1L << (attempt - 1)), 1600L));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            throw new AmqpRejectAndDontRequeueException("事件处理重试耗尽: " + envelope.get("eventId"), last);
        }
    }
}