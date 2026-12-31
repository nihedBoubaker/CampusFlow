package com.campusflow.attendance.config;

import com.campusflow.attendance.entity.Attendance;
import com.campusflow.attendance.entity.AttendanceStatus;
import com.campusflow.attendance.repository.AttendanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
@Slf4j
public class AttendanceDataSeeder implements CommandLineRunner {

    private final AttendanceRepository attendanceRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (attendanceRepository.count() > 0) {
            log.info("Attendance seed skipped: {} record(s) already exist", attendanceRepository.count());
            return;
        }
        // Session 1 (2026-12-14, subject 1, group 1, professor 1)
        seed(1L, 1L, 1L, 1L, LocalDate.of(2026, 12, 14), AttendanceStatus.PRESENT, 1L, null, null);
        seed(2L, 1L, 1L, 1L, LocalDate.of(2026, 12, 14), AttendanceStatus.ABSENT, 1L, "Absence non justifiee", null);
        seed(3L, 1L, 1L, 1L, LocalDate.of(2026, 12, 14), AttendanceStatus.PRESENT, 1L, null, null);
        // Session 2 (2026-12-16, subject 1, group 1, professor 1)
        seed(1L, 2L, 1L, 1L, LocalDate.of(2026, 12, 16), AttendanceStatus.PRESENT, 1L, null, null);
        seed(2L, 2L, 1L, 1L, LocalDate.of(2026, 12, 16), AttendanceStatus.ABSENT, 1L, null, null);
        seed(3L, 2L, 1L, 1L, LocalDate.of(2026, 12, 16), AttendanceStatus.LATE, 1L, "Retard de 15 minutes", null);
        // Session 3 (2026-12-15, subject 2, group 2, professor 2)
        seed(4L, 3L, 2L, 2L, LocalDate.of(2026, 12, 15), AttendanceStatus.PRESENT, 2L, null, null);
        seed(5L, 3L, 2L, 2L, LocalDate.of(2026, 12, 15), AttendanceStatus.ABSENT, 2L, null, null);
        // Session 4 (2026-12-18, subject 3, group 1, professor 1)
        seed(1L, 4L, 3L, 1L, LocalDate.of(2026, 12, 18), AttendanceStatus.EXCUSED, 1L, "Absence justifiee (justificatif 1)", 1L);
        seed(2L, 4L, 3L, 1L, LocalDate.of(2026, 12, 18), AttendanceStatus.ABSENT, 1L, null, null);
        seed(3L, 4L, 3L, 1L, LocalDate.of(2026, 12, 18), AttendanceStatus.PRESENT, 1L, null, null);
        log.info("Attendance seed completed: {} records created (ids 1-11)", attendanceRepository.count());
    }

    private void seed(Long studentId, Long sessionId, Long subjectId, Long groupId, LocalDate date,
                      AttendanceStatus status, Long recordedBy, String note, Long justificationId) {
        Attendance attendance = Attendance.builder()
                .studentId(studentId)
                .sessionId(sessionId)
                .subjectId(subjectId)
                .groupId(groupId)
                .sessionDate(date)
                .status(status)
                .recordedBy(recordedBy)
                .note(note)
                .justificationId(justificationId)
                .build();
        attendanceRepository.save(attendance);
    }
}
