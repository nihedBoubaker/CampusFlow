package com.campusflow.common.messaging;

import com.campusflow.common.events.EventTopology;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ topology shared by attendance-service, justification-service and
 * notification-service. Every service declares the same idempotent topology so
 * the exchange and queues exist before the first message is published.
 *
 * <ul>
 *   <li>Topic exchange {@code campusflow.events} routes events by routing key.</li>
 *   <li>Each notification queue has its own dead-letter queue on
 *       {@code campusflow.dlx} for messages that fail after all retries.</li>
 * </ul>
 */
@Configuration
@Slf4j
public class RabbitMqConfig {

    @Bean
    // Topic exchange principal : les événements sont routés vers les files selon leur routing key.
    public TopicExchange campusFlowEventsExchange() {
        return new TopicExchange(EventTopology.EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange campusFlowDeadLetterExchange() {
        return new TopicExchange(EventTopology.DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    // Files durables du consommateur : chacune est configurée avec sa file morte (dead-letter queue).
    public Queue notificationAttendanceQueue() {
        return durableQueueWithDlq(EventTopology.NOTIFICATION_ATTENDANCE_QUEUE, EventTopology.NOTIFICATION_ATTENDANCE_DLQ);
    }

    @Bean
    public Queue notificationAttendanceStatusQueue() {
        return durableQueueWithDlq(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_QUEUE, EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ);
    }

    @Bean
    public Queue notificationJustificationQueue() {
        return durableQueueWithDlq(EventTopology.NOTIFICATION_JUSTIFICATION_QUEUE, EventTopology.NOTIFICATION_JUSTIFICATION_DLQ);
    }

    @Bean
    // Files mortes sans consommateur : elles conservent les messages en échec pour analyse.
    public Queue notificationAttendanceDlq() {
        return QueueBuilder.durable(EventTopology.NOTIFICATION_ATTENDANCE_DLQ).build();
    }

    @Bean
    public Queue notificationAttendanceStatusDlq() {
        return QueueBuilder.durable(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ).build();
    }

    @Bean
    public Queue notificationJustificationDlq() {
        return QueueBuilder.durable(EventTopology.NOTIFICATION_JUSTIFICATION_DLQ).build();
    }

    @Bean
    // Liaisons entre le topic exchange et les files de notification (une clé de routage par type d'événement).
    public Binding notificationAttendanceBinding(@Qualifier("notificationAttendanceQueue") Queue queue,
                                                 @Qualifier("campusFlowEventsExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.ATTENDANCE_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding notificationAttendanceStatusBinding(@Qualifier("notificationAttendanceStatusQueue") Queue queue,
                                                       @Qualifier("campusFlowEventsExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY);
    }

    @Bean
    public Binding notificationJustificationBinding(@Qualifier("notificationJustificationQueue") Queue queue,
                                                    @Qualifier("campusFlowEventsExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY);
    }

    @Bean
    // Les files mortes sont reliées à l'exchange DLX avec le nom de la file comme clé de routage.
    public Binding notificationAttendanceDlqBinding(@Qualifier("notificationAttendanceDlq") Queue queue,
                                                    @Qualifier("campusFlowDeadLetterExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.NOTIFICATION_ATTENDANCE_DLQ);
    }

    @Bean
    public Binding notificationAttendanceStatusDlqBinding(@Qualifier("notificationAttendanceStatusDlq") Queue queue,
                                                          @Qualifier("campusFlowDeadLetterExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ);
    }

    @Bean
    public Binding notificationJustificationDlqBinding(@Qualifier("notificationJustificationDlq") Queue queue,
                                                       @Qualifier("campusFlowDeadLetterExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(EventTopology.NOTIFICATION_JUSTIFICATION_DLQ);
    }

    /**
     * JSON converter for AMQP messages. Type mapping is inferred from the
     * @RabbitListener method parameter, so no arbitrary class can be
     * instantiated from an incoming message header.
     */
    @Bean
    // Sérialisation JSON des événements ; le type cible est déduit du paramètre du @RabbitListener (sécurité).
    public MessageConverter campusFlowMessageConverter() {
        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        converter.setTypePrecedence(JacksonJavaTypeMapper.TypePrecedence.INFERRED);
        converter.setAlwaysConvertToInferredType(true);
        return converter;
    }

    /**
     * Publisher confirms/returns callbacks: a message rejected by the broker or
     * returned as unroutable is logged with its event id for investigation.
     */
    @Bean
    // Active les confirmations de publication et le retour des messages non routables, journalisés avec l'eventId.
    public RabbitTemplateCustomizer campusFlowRabbitTemplateCustomizer() {
        return template -> {
            template.setMandatory(true);
            template.setConfirmCallback((correlationData, ack, cause) -> {
                String id = correlationData != null ? correlationData.getId() : "unknown";
                if (ack) {
                    log.debug("RabbitMQ acknowledged event {}", id);
                } else {
                    log.error("RabbitMQ rejected event {}: {}", id, cause);
                }
            });
            template.setReturnsCallback(returned -> log.error(
                    "Unroutable event returned by RabbitMQ: exchange='{}', routingKey='{}', replyCode={}, replyText='{}'",
                    returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText()));
        };
    }

    // Fabrique une file durable dont les messages rejetés sont redirigés vers l'exchange DLX puis vers sa DLQ.
    private Queue durableQueueWithDlq(String queueName, String deadLetterRoutingKey) {
        return QueueBuilder.durable(queueName)
                .deadLetterExchange(EventTopology.DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(deadLetterRoutingKey)
                .build();
    }
}
