package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.Transport;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.*;
import com.rabbitmq.client.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/** RabbitMQ 持久投递与确认；spool 仅为显式离线合成模式，不把文件成功冒充 MQ 成功。 */
@Component
public final class MessageTransport implements Transport {
    private final Environment env;
    private final ObjectMapper json;
    public MessageTransport(Environment env, ObjectMapper json) { this.env = env; this.json = json; }
    public String mode() { return env.getProperty("ASP_ADMIN_TRANSPORT", "disabled"); }
    public Connection connect() throws Exception {
        var factory = new ConnectionFactory();
        factory.setHost(env.getProperty("ASP_ADMIN_MQ_HOST", "127.0.0.1"));
        factory.setPort(env.getProperty("ASP_ADMIN_MQ_PORT", Integer.class, 5672));
        factory.setUsername(env.getRequiredProperty("ASP_ADMIN_MQ_USERNAME"));
        factory.setPassword(env.getRequiredProperty("ASP_ADMIN_MQ_PASSWORD"));
        factory.setVirtualHost(env.getProperty("ASP_ADMIN_MQ_VHOST", "/"));
        factory.setConnectionTimeout(2000); factory.setHandshakeTimeout(2000);
        return factory.newConnection("scholaris-admin");
    }
    @Override public boolean available() {
        if (mode().equals("spool")) return env.containsProperty("ASP_ADMIN_COMMANDS_FILE");
        if (!mode().equals("rabbit")) return false;
        try (var connection = connect(); var channel = connection.createChannel()) {
            channel.exchangeDeclarePassive(env.getRequiredProperty("ASP_ADMIN_MQ_EXCHANGE")); return true;
        } catch (Exception e) { return false; }
    }
    @Override public void publish(Object event) {
        try {
            byte[] body = json.writeValueAsBytes(event);
            if (mode().equals("spool")) {
                Path path = Path.of(env.getRequiredProperty("ASP_ADMIN_COMMANDS_FILE"));
                Files.createDirectories(path.toAbsolutePath().getParent());
                try (var channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                    var buffer = ByteBuffer.wrap((new String(body, StandardCharsets.UTF_8) + "\n").getBytes(StandardCharsets.UTF_8));
                    while (buffer.hasRemaining()) channel.write(buffer);
                    channel.force(true);
                }
            } else if (mode().equals("rabbit")) {
                JsonNode node = json.valueToTree(event);
                try (var connection = connect(); var channel = connection.createChannel()) {
                    channel.confirmSelect();
                    final boolean[] returned = {false};
                    channel.addReturnListener(r -> returned[0] = true);
                    channel.basicPublish(env.getRequiredProperty("ASP_ADMIN_MQ_EXCHANGE"), node.path("eventType").asText(), true,
                            new AMQP.BasicProperties.Builder().contentType("application/json").deliveryMode(2).messageId(node.path("eventId").asText()).build(), body);
                    channel.waitForConfirmsOrDie(3000);
                    if (returned[0]) throw new TimeoutException("消息没有路由");
                }
            } else throw new AdminProblem(50301, "消息传输未配置");
        } catch (AdminProblem e) { throw e; }
        catch (Exception e) { throw new AdminProblem(50301, "消息投递尚未确认"); }
    }
}
