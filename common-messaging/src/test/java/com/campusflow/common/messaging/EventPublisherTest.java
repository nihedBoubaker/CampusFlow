package com.campusflow.common.messaging;

import com.campusflow.common.events.DomainEvent;
import com.campusflow.common.events.EventTopology;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class EventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;
    @InjectMocks
    private EventPublisher eventPublisher;

    @AfterEach
    void clearTransactionState() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    private record TestEvent(String eventId, String routingKey) implements DomainEvent {
    }

    @Test
    void publishSendsEventImmediatelyWhenNoTransactionIsActive() {
        TestEvent event = new TestEvent("evt-1", EventTopology.ATTENDANCE_CREATED_ROUTING_KEY);

        eventPublisher.publishAfterCommit(event);

        ArgumentCaptor<MessagePostProcessor> processorCaptor = ArgumentCaptor.forClass(MessagePostProcessor.class);
        ArgumentCaptor<CorrelationData> correlationCaptor = ArgumentCaptor.forClass(CorrelationData.class);
        verify(rabbitTemplate).convertAndSend(eq(EventTopology.EVENTS_EXCHANGE), eq("attendance.created"),
                same(event), processorCaptor.capture(), correlationCaptor.capture());

        MessageProperties properties = new MessageProperties();
        Message processed = processorCaptor.getValue().postProcessMessage(new Message("{}".getBytes(StandardCharsets.UTF_8), properties));
        assertEquals("evt-1", processed.getMessageProperties().getMessageId());
        assertEquals(MessageProperties.CONTENT_TYPE_JSON, processed.getMessageProperties().getContentType());
        assertEquals("UTF-8", processed.getMessageProperties().getContentEncoding());
        assertEquals("evt-1", correlationCaptor.getValue().getId());
    }

    @Test
    void publishDefersSendingUntilTransactionCommit() {
        TestEvent event = new TestEvent("evt-2", EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        eventPublisher.publishAfterCommit(event);

        verifyNoInteractions(rabbitTemplate);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        verify(rabbitTemplate).convertAndSend(eq(EventTopology.EVENTS_EXCHANGE), eq("justification.decided"),
                same(event), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void publishDoesNotSendEventWhenTransactionRollsBack() {
        TestEvent event = new TestEvent("evt-3", EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        eventPublisher.publishAfterCommit(event);

        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void publishSwallowsAmqpExceptionWhenBrokerIsUnavailable() {
        TestEvent event = new TestEvent("evt-4", EventTopology.ATTENDANCE_CREATED_ROUTING_KEY);
        doThrow(new AmqpException("broker down")).when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(), any(MessagePostProcessor.class), any(CorrelationData.class));

        assertDoesNotThrow(() -> eventPublisher.publishAfterCommit(event));

        verify(rabbitTemplate).convertAndSend(eq(EventTopology.EVENTS_EXCHANGE), eq("attendance.created"),
                same(event), any(MessagePostProcessor.class), any(CorrelationData.class));
    }
}
