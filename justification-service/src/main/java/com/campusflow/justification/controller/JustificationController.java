package com.campusflow.justification.controller;

import com.campusflow.justification.dto.JustificationDecisionRequest;
import com.campusflow.justification.dto.JustificationFile;
import com.campusflow.justification.dto.JustificationHistoryResponse;
import com.campusflow.justification.dto.JustificationResponse;
import com.campusflow.justification.entity.JustificationStatus;
import com.campusflow.justification.service.JustificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/justifications")
@RequiredArgsConstructor
@Tag(name = "Justifications", description = "Absence justifications: upload (PDF/PNG/JPEG), administrative decision, history, file download")
// Endpoints REST des justificatifs : dépôt multipart, décision administrative, historique et téléchargement.
public class JustificationController {

    private final JustificationService justificationService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Submit a justification for an absence (STUDENT only)",
            description = "The student submits a PDF, PNG or JPEG file (max 5 MB) for one of their own ABSENT or LATE attendance records. The attendance is verified through attendance-service. A second pending justification for the same attendance is refused with 409.")
    public JustificationResponse submit(@Parameter(description = "Identifier of the ABSENT or LATE attendance record") @RequestParam Long attendanceId,
                                        @Parameter(description = "Optional explanation provided by the student") @RequestParam(required = false) String reason,
                                        @Parameter(description = "Justification file: PDF, PNG or JPEG (max 5 MB)") @RequestPart("file") MultipartFile file) {
        return justificationService.submit(attendanceId, reason, file);
    }

    @GetMapping
    @Operation(summary = "List all justifications with optional filters (ADMIN)")
    public List<JustificationResponse> findAll(@Parameter(description = "Filter by status: PENDING, APPROVED or REJECTED") @RequestParam(required = false) JustificationStatus status,
                                               @Parameter(description = "Filter by student id") @RequestParam(required = false) Long studentId) {
        return justificationService.findAll(status, studentId);
    }

    @GetMapping("/student/{studentId}")
    @Operation(summary = "List justifications of a student", description = "ADMIN, or the STUDENT themself.")
    public List<JustificationResponse> findByStudent(@PathVariable Long studentId) {
        return justificationService.findByStudent(studentId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a justification by id", description = "ADMIN, or the owning STUDENT.")
    public JustificationResponse findById(@PathVariable Long id) {
        return justificationService.findById(id);
    }

    @GetMapping("/{id}/file")
    @Operation(summary = "Download the supporting file of a justification", description = "ADMIN, or the owning STUDENT. Returns the original file with its content type.")
    public ResponseEntity<byte[]> downloadFile(@PathVariable Long id) {
        JustificationFile file = justificationService.downloadFile(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .body(file.data());
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Get the decision history of a justification", description = "ADMIN, or the owning STUDENT. Records SUBMITTED, APPROVED and REJECTED actions with author and comment.")
    public List<JustificationHistoryResponse> findHistory(@PathVariable Long id) {
        return justificationService.findHistory(id);
    }

    @PutMapping("/{id}/approve")
    @Operation(summary = "Approve a pending justification (ADMIN)",
            description = "Calls attendance-service to mark the absence as EXCUSED, records the decision in the history and sends a JUSTIFICATION_APPROVED notification to the student.")
    // Approbation d'un justificatif en attente : délègue au service l'excuse de l'absence puis la publication de la décision.
    public JustificationResponse approve(@PathVariable Long id) {
        return justificationService.approve(id);
    }

    @PutMapping("/{id}/reject")
    @Operation(summary = "Reject a pending justification (ADMIN)",
            description = "The rejection reason is mandatory. Records the decision in the history and sends a JUSTIFICATION_REJECTED notification containing the reason to the student.")
    // Rejet d'un justificatif en attente : le motif est obligatoire et est transmis à l'étudiant dans la notification.
    public JustificationResponse reject(@PathVariable Long id, @Valid @RequestBody JustificationDecisionRequest request) {
        return justificationService.reject(id, request);
    }
}
