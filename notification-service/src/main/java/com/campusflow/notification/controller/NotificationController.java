package com.campusflow.notification.controller;

import com.campusflow.notification.dto.NotificationRequest;
import com.campusflow.notification.dto.NotificationResponse;
import com.campusflow.notification.dto.UnreadCountResponse;
import com.campusflow.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "Persistent notifications stored in database for students and administrators")
// Endpoints REST des notifications persistées : création manuelle, lecture, marquage lu et compteur de non-lues.
public class NotificationController {

    private final NotificationService notificationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a notification manually (ADMIN, PROFESSOR)", description = "Manual creation endpoint. Automatic notifications (absences, threshold alerts, justification decisions) are created asynchronously from RabbitMQ events consumed by notification-service. recipientRole is STUDENT or ADMIN; type is ABSENCE_RECORDED, ABSENCE_THRESHOLD_EXCEEDED, JUSTIFICATION_APPROVED, JUSTIFICATION_REJECTED or INFO.")
    public NotificationResponse create(@Valid @RequestBody NotificationRequest request) {
        return notificationService.create(request);
    }

    @GetMapping
    @Operation(summary = "List notifications of the authenticated user", description = "ADMIN gets administrator notifications (optionally filtered by studentId to inspect a student's notifications), a STUDENT gets their own notifications, a PROFESSOR gets notifications addressed to their user id.")
    public List<NotificationResponse> findAll(@Parameter(description = "ADMIN only: inspect notifications of a given student") @RequestParam(required = false) Long studentId) {
        return notificationService.findForCurrentUser(studentId);
    }

    @GetMapping("/my")
    @Operation(summary = "List my notifications (same as GET /api/notifications)")
    public List<NotificationResponse> findMy(@RequestParam(required = false) Long studentId) {
        return notificationService.findForCurrentUser(studentId);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Count unread notifications of the authenticated user", description = "ADMIN can pass studentId to count unread notifications of a given student.")
    public UnreadCountResponse unreadCount(@RequestParam(required = false) Long studentId) {
        return notificationService.unreadCount(studentId);
    }

    @PutMapping("/read-all")
    @Operation(summary = "Mark all notifications of the authenticated user as read")
    public UnreadCountResponse markAllAsRead(@RequestParam(required = false) Long studentId) {
        return notificationService.markAllAsRead(studentId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a notification by id", description = "Access is restricted to the addressee of the notification.")
    public NotificationResponse findById(@PathVariable Long id) {
        return notificationService.findById(id);
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "Mark a notification as read", description = "Sets the read flag and the read timestamp. Access is restricted to the addressee.")
    public NotificationResponse markAsRead(@PathVariable Long id) {
        return notificationService.markAsRead(id);
    }
}
