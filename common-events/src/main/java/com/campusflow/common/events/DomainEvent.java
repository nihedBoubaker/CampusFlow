package com.campusflow.common.events;

/**
 * Contract implemented by every domain event published on RabbitMQ.
 * eventId is the idempotency key used by consumers to ignore redelivered
 * messages; routingKey is the topic key used by the topic exchange.
 */
public interface DomainEvent {

    String eventId();

    String routingKey();
}
