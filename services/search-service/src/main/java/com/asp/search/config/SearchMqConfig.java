package com.asp.search.config;

import com.asp.search.index.ProjectionConsumer;
import com.asp.search.index.ProjectionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * output.ingested 投影消费（asp.search.mq.enabled=true 启用）。
 * 拓扑与 data-plane/commons/mq.py 一致：scholaris.events topic 交换机，
 * 队列 search.projection 绑定 output.ingested，挂死信 scholaris.events.dlx。
 */
@Configuration
@ConditionalOnProperty(name = "asp.search.mq.enabled", havingValue = "true")
public class SearchMqConfig {

    public static final String EXCHANGE = "scholaris.events";
    public static final String DLX = "scholaris.events.dlx";
    public static final String QUEUE = "search.projection";

    @Bean
    public TopicExchange searchEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange searchDlxExchange() {
        return new TopicExchange(DLX, true, false);
    }

    @Bean
    public Queue searchProjectionQueue() {
        return QueueBuilder.durable(QUEUE)
                .deadLetterExchange(DLX)
                .deadLetterRoutingKey(QUEUE + ".dead")
                .build();
    }

    @Bean
    public Queue searchProjectionDlq() {
        return QueueBuilder.durable(QUEUE + ".dlq").build();
    }

    @Bean
    public Binding searchDlqBinding() {
        return BindingBuilder.bind(searchProjectionDlq()).to(searchDlxExchange()).with(QUEUE + ".dead");
    }

    @Bean
    public Binding searchProjectionBinding() {
        return BindingBuilder.bind(searchProjectionQueue()).to(searchEventsExchange()).with("output.ingested");
    }

    @Bean
    public ProjectionService projectionService(JdbcTemplate jdbc, ProjectionConsumer consumer) {
        return new ProjectionService(jdbc, consumer);
    }

    @Bean
    public SearchProjectionListener searchProjectionListener(ProjectionService projection, ObjectMapper json) {
        return new SearchProjectionListener(projection, json);
    }

    /** 薄事件 → MySQL 公开投影 → ES 索引。 */
    public static class SearchProjectionListener {
        private final ProjectionService projection;
        private final ObjectMapper json;

        public SearchProjectionListener(ProjectionService projection, ObjectMapper json) {
            this.projection = projection;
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
            try {
                projection.project(envelope);
            } catch (RuntimeException e) {
                throw new AmqpRejectAndDontRequeueException("投影处理失败: " + envelope.get("eventId"), e);
            }
        }
    }
}