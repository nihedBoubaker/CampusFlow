package com.campusflow.common.messaging;

import com.campusflow.common.events.DomainEvent;
import com.campusflow.common.events.EventTopology;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;

/**
 * Publishes domain events to RabbitMQ. When a transaction is active the
 * message is only sent after the commit (afterCommit), so consumers never
 * receive an event whose database write was rolled back.
 */
@Component
@Slf4j
public class EventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public EventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    // Si une transaction est active, l'envoi est différé au commit pour ne jamais publier un événement annulé.
    public void publishAfterCommit(DomainEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(event);
                }
            });
        } else {
            send(event);
        }
    }

    // Dépose l'événement sur le topic exchange avec son eventId comme identifiant de corrélation.
    void send(DomainEvent event) {
        CorrelationData correlationData = new CorrelationData(event.eventId());
        try {
            rabbitTemplate.convertAndSend(EventTopology.EVENTS_EXCHANGE, event.routingKey(), event, message -> {
                MessageProperties properties = message.getMessageProperties();
                properties.setMessageId(event.eventId());
                properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                properties.setContentEncoding(StandardCharsets.UTF_8.name());
                return message;
            }, correlationData);
            log.info("Published {} (eventId={}) on '{}' with routing key '{}'", event.getClass().getSimpleName(),
                    event.eventId(), EventTopology.EVENTS_EXCHANGE, event.routingKey());
        } catch (AmqpException ex) {
            // The business transaction is already committed: log the failure
            // instead of failing the HTTP request. See README (limitations).
            log.error("Unable to publish {} (eventId={}) on routing key '{}': {}", event.getClass().getSimpleName(),
                    event.eventId(), event.routingKey(), ex.getMessage());
        }
    }
}
