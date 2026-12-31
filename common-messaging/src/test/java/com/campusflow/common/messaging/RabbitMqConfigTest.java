package com.campusflow.common.messaging;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.EventTopology;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.AbstractJacksonMessageConverter;
import org.springframework.amqp.support.converter.JacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.MessageConverter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RabbitMqConfigTest {

    private final RabbitMqConfig config = new RabbitMqConfig();

    @Test
    void declaresDurableTopicExchangesForEventsAndDeadLetters() {
        TopicExchange events = config.campusFlowEventsExchange();
        assertEquals(EventTopology.EVENTS_EXCHANGE, events.getName());
        assertTrue(events.isDurable());
        assertEquals("topic", events.getType());

        TopicExchange dlx = config.campusFlowDeadLetterExchange();
        assertEquals(EventTopology.DEAD_LETTER_EXCHANGE, dlx.getName());
        assertTrue(dlx.isDurable());
        assertEquals("topic", dlx.getType());
    }

    @Test
    void notificationQueuesAreDurableAndDeadLetteredToTheirDedicatedDlq() {
        assertQueueDeadLettered(config.notificationAttendanceQueue(), EventTopology.NOTIFICATION_ATTENDANCE_QUEUE,
                EventTopology.NOTIFICATION_ATTENDANCE_DLQ);
        assertQueueDeadLettered(config.notificationAttendanceStatusQueue(), EventTopology.NOTIFICATION_ATTENDANCE_STATUS_QUEUE,
                EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ);
        assertQueueDeadLettered(config.notificationJustificationQueue(), EventTopology.NOTIFICATION_JUSTIFICATION_QUEUE,
                EventTopology.NOTIFICATION_JUSTIFICATION_DLQ);

        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_DLQ, config.notificationAttendanceDlq().getName());
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ, config.notificationAttendanceStatusDlq().getName());
        assertEquals(EventTopology.NOTIFICATION_JUSTIFICATION_DLQ, config.notificationJustificationDlq().getName());
    }

    @Test
    void bindingsRouteEventsAndDeadLettersByRoutingKey() {
        TopicExchange events = config.campusFlowEventsExchange();
        TopicExchange dlx = config.campusFlowDeadLetterExchange();

        Binding attendance = config.notificationAttendanceBinding(config.notificationAttendanceQueue(), events);
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_QUEUE, attendance.getDestination());
        assertEquals(EventTopology.EVENTS_EXCHANGE, attendance.getExchange());
        assertEquals(EventTopology.ATTENDANCE_CREATED_ROUTING_KEY, attendance.getRoutingKey());

        Binding status = config.notificationAttendanceStatusBinding(config.notificationAttendanceStatusQueue(), events);
        assertEquals(EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY, status.getRoutingKey());

        Binding justification = config.notificationJustificationBinding(config.notificationJustificationQueue(), events);
        assertEquals(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY, justification.getRoutingKey());

        Binding attendanceDlq = config.notificationAttendanceDlqBinding(config.notificationAttendanceDlq(), dlx);
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_DLQ, attendanceDlq.getRoutingKey());
        assertEquals(EventTopology.DEAD_LETTER_EXCHANGE, attendanceDlq.getExchange());

        Binding statusDlq = config.notificationAttendanceStatusDlqBinding(config.notificationAttendanceStatusDlq(), dlx);
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_DLQ, statusDlq.getRoutingKey());

        Binding justificationDlq = config.notificationJustificationDlqBinding(config.notificationJustificationDlq(), dlx);
        assertEquals(EventTopology.NOTIFICATION_JUSTIFICATION_DLQ, justificationDlq.getRoutingKey());
    }

    @Test
    void messageConverterUsesInferredTypeAndRoundTripsDomainEvents() {
        MessageConverter bean = config.campusFlowMessageConverter();
        AbstractJacksonMessageConverter converter = assertInstanceOf(AbstractJacksonMessageConverter.class, bean);
        assertEquals(JacksonJavaTypeMapper.TypePrecedence.INFERRED, converter.getTypePrecedence());

        AttendanceCreatedEvent event = new AttendanceCreatedEvent("evt-json-1", 12L, 2L, "Yassine Benali", 4L,
                "Seance 1 - Spring Boot Fundamentals", 1L, 1L, LocalDate.parse("2026-12-14"), "ABSENT", true,
                40.0, 25.0, Instant.parse("2026-12-14T10:00:00Z"));
        org.springframework.amqp.core.Message message = converter.toMessage(event, new org.springframework.amqp.core.MessageProperties());
        assertTrue(message.getMessageProperties().getContentType().startsWith("application/json"));
        // @RabbitListener methods give the converter the inferred type of the listener parameter.
        message.getMessageProperties().setInferredArgumentType(AttendanceCreatedEvent.class);

        Object converted = converter.fromMessage(message);
        assertEquals(event, converted);
    }

    private void assertQueueDeadLettered(Queue queue, String expectedName, String expectedDlq) {
        assertEquals(expectedName, queue.getName());
        assertTrue(queue.isDurable());
        Map<String, Object> arguments = queue.getArguments();
        assertEquals(EventTopology.DEAD_LETTER_EXCHANGE, arguments.get("x-dead-letter-exchange"));
        assertEquals(expectedDlq, arguments.get("x-dead-letter-routing-key"));
    }
}
