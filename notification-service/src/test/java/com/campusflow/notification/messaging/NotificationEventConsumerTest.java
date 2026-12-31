package com.campusflow.notification.messaging;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.EventTopology;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.notification.service.NotificationEventService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class NotificationEventConsumerTest {

    @Mock
    private NotificationEventService notificationEventService;
    @InjectMocks
    private NotificationEventConsumer consumer;

    @Test
    void attendanceCreatedListenerDelegatesToTheEventService() throws Exception {
        AttendanceCreatedEvent event = new AttendanceCreatedEvent("evt-1", 12L, 2L, "Yassine Benali", 4L,
                "Seance 1", 1L, 1L, LocalDate.parse("2026-12-14"), "ABSENT", false, 20.0, 25.0,
                Instant.parse("2026-12-14T10:00:00Z"));

        consumer.onAttendanceCreated(event);

        verify(notificationEventService).handleAttendanceCreated(event);
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_QUEUE, queueOf("onAttendanceCreated", AttendanceCreatedEvent.class));
    }

    @Test
    void attendanceStatusChangedListenerDelegatesToTheEventService() throws Exception {
        AttendanceStatusChangedEvent event = new AttendanceStatusChangedEvent("evt-2", 13L, 3L, "Chloe Martin", 5L,
                "Seance 2", LocalDate.parse("2026-12-15"), "LATE", "ABSENT", null, false, 20.0, 25.0,
                Instant.parse("2026-12-15T09:00:00Z"));

        consumer.onAttendanceStatusChanged(event);

        verify(notificationEventService).handleAttendanceStatusChanged(event);
        assertEquals(EventTopology.NOTIFICATION_ATTENDANCE_STATUS_QUEUE,
                queueOf("onAttendanceStatusChanged", AttendanceStatusChangedEvent.class));
    }

    @Test
    void justificationDecidedListenerDelegatesToTheEventService() throws Exception {
        JustificationDecidedEvent event = new JustificationDecidedEvent("evt-3", 2L, 8L, 5L,
                JustificationDecision.APPROVED, null, Instant.parse("2026-12-16T11:00:00Z"));

        consumer.onJustificationDecided(event);

        verify(notificationEventService).handleJustificationDecided(event);
        assertEquals(EventTopology.NOTIFICATION_JUSTIFICATION_QUEUE,
                queueOf("onJustificationDecided", JustificationDecidedEvent.class));
    }

    @Test
    void listenerExceptionsPropagateSoRabbitMqRetriesThenDeadLetters() {
        AttendanceCreatedEvent event = new AttendanceCreatedEvent("evt-4", 12L, 2L, "Yassine Benali", 4L,
                "Seance 1", 1L, 1L, LocalDate.parse("2026-12-14"), "ABSENT", false, 20.0, 25.0,
                Instant.parse("2026-12-14T10:00:00Z"));
        doThrow(new IllegalStateException("database unavailable")).when(notificationEventService).handleAttendanceCreated(any());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> consumer.onAttendanceCreated(event));
        assertEquals("database unavailable", ex.getMessage());
    }

    private String queueOf(String methodName, Class<?> parameterType) throws Exception {
        Method method = NotificationEventConsumer.class.getMethod(methodName, parameterType);
        RabbitListener annotation = method.getAnnotation(RabbitListener.class);
        return annotation.queues()[0];
    }
}
