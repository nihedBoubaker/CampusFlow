package com.campusflow.common.events;

/**
 * Names of the RabbitMQ exchanges, queues, dead-letter queues and routing keys
 * shared by all CampusFlow services. Centralising them avoids typos between
 * producers (attendance-service, justification-service) and the consumer
 * (notification-service).
 */
public final class EventTopology {

    /** Topic exchange receiving every domain event. */
    public static final String EVENTS_EXCHANGE = "campusflow.events";

    /** Dead-letter exchange receiving messages that could not be processed. */
    public static final String DEAD_LETTER_EXCHANGE = "campusflow.dlx";

    // Clés de routage publiées par les services producteurs (attendance-service, justification-service).
    public static final String ATTENDANCE_CREATED_ROUTING_KEY = "attendance.created";
    public static final String ATTENDANCE_STATUS_CHANGED_ROUTING_KEY = "attendance.status.changed";
    public static final String JUSTIFICATION_DECIDED_ROUTING_KEY = "justification.decided";

    // Files durables consommées par notification-service (une file par type d'événement).
    public static final String NOTIFICATION_ATTENDANCE_QUEUE = "notification.attendance.queue";
    public static final String NOTIFICATION_ATTENDANCE_STATUS_QUEUE = "notification.attendance-status.queue";
    public static final String NOTIFICATION_JUSTIFICATION_QUEUE = "notification.justification.queue";

    // Files mortes (DLQ) associées : elles reçoivent les messages non traités après les tentatives de retry.
    public static final String NOTIFICATION_ATTENDANCE_DLQ = "notification.attendance.dlq";
    public static final String NOTIFICATION_ATTENDANCE_STATUS_DLQ = "notification.attendance-status.dlq";
    public static final String NOTIFICATION_JUSTIFICATION_DLQ = "notification.justification.dlq";

    // Classe utilitaire de constantes : constructeur privé pour empêcher l'instanciation.
    private EventTopology() {
    }
}
