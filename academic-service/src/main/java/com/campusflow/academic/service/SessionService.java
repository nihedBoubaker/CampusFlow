package com.campusflow.academic.service;

import com.campusflow.academic.client.ProfessorClient;
import com.campusflow.academic.client.RemoteProfessorResponse;
import com.campusflow.academic.dto.SessionRequest;
import com.campusflow.academic.dto.SessionResponse;
import com.campusflow.academic.dto.TimetableResponse;
import com.campusflow.academic.entity.CourseSession;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.Subject;
import com.campusflow.academic.mapper.AcademicMapper;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SubjectRepository;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class SessionService {

    private final CourseSessionRepository courseSessionRepository;
    private final SubjectRepository subjectRepository;
    private final GroupRepository groupRepository;
    private final ProfessorClient professorClient;

    @Transactional
    // Vérifie la matière, le groupe, que le professeur enseigne la matière (professor-service) puis les conflits d'emploi du temps.
    public SessionResponse create(SessionRequest request) {
        Subject subject = getSubject(request.subjectId());
        Group group = getGroup(request.groupId());
        verifyProfessorTeachesSubject(request.professorId(), subject);
        validateTimes(request);
        checkConflicts(request, null);

        CourseSession session = CourseSession.builder()
                .title(request.title().trim())
                .subject(subject)
                .group(group)
                .professorId(request.professorId())
                .room(blankToNull(request.room()))
                .date(request.date())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .build();
        return AcademicMapper.toResponse(courseSessionRepository.save(session));
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> findAll(Long professorId, Long groupId, Long subjectId) {
        return courseSessionRepository.findAllByOrderByDateAscStartTimeAsc().stream()
                .filter(session -> professorId == null || session.getProfessorId().equals(professorId))
                .filter(session -> groupId == null || session.getGroup().getId().equals(groupId))
                .filter(session -> subjectId == null || session.getSubject().getId().equals(subjectId))
                .map(AcademicMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SessionResponse findById(Long id) {
        return AcademicMapper.toResponse(getSession(id));
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> findByProfessor(Long professorId) {
        return courseSessionRepository.findByProfessorIdOrderByDateAscStartTimeAsc(professorId).stream()
                .map(AcademicMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> findByGroup(Long groupId) {
        return courseSessionRepository.findByGroupIdOrderByDateAscStartTimeAsc(groupId).stream()
                .map(AcademicMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> findBySubject(Long subjectId) {
        return courseSessionRepository.findBySubjectIdOrderByDateAscStartTimeAsc(subjectId).stream()
                .map(AcademicMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    // Regroupe les séances par jour dans un TreeMap pour obtenir un ordre chronologique.
    public TimetableResponse timetable(Long groupId, Long professorId, LocalDate from, LocalDate to) {
        if (groupId == null && professorId == null) {
            throw new BadRequestException("At least one of groupId or professorId is required for a timetable");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Timetable start date must not be after end date");
        }
        Group group = groupId == null ? null : getGroup(groupId);
        List<SessionResponse> sessions = courseSessionRepository.findTimetable(groupId, professorId, from, to).stream()
                .map(AcademicMapper::toResponse)
                .toList();
        // TreeMap keeps the days in chronological order, sessions inside a day are already ordered by startTime.
        Map<LocalDate, List<SessionResponse>> sessionsByDay = new TreeMap<>();
        for (SessionResponse session : sessions) {
            sessionsByDay.computeIfAbsent(session.date(), day -> new ArrayList<>()).add(session);
        }
        List<TimetableResponse.DaySchedule> days = sessionsByDay.entrySet().stream()
                .map(entry -> new TimetableResponse.DaySchedule(entry.getKey(), entry.getKey().getDayOfWeek().name(),
                        List.copyOf(entry.getValue())))
                .toList();
        return new TimetableResponse(groupId, group == null ? null : group.getName(), professorId, from, to,
                sessions.size(), days);
    }

    @Transactional
    public SessionResponse update(Long id, SessionRequest request) {
        CourseSession session = getSession(id);
        Subject subject = getSubject(request.subjectId());
        Group group = getGroup(request.groupId());
        verifyProfessorTeachesSubject(request.professorId(), subject);
        validateTimes(request);
        checkConflicts(request, id);

        session.setTitle(request.title().trim());
        session.setSubject(subject);
        session.setGroup(group);
        session.setProfessorId(request.professorId());
        session.setRoom(blankToNull(request.room()));
        session.setDate(request.date());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        return AcademicMapper.toResponse(courseSessionRepository.save(session));
    }

    @Transactional
    public void delete(Long id) {
        courseSessionRepository.delete(getSession(id));
    }

    private void validateTimes(SessionRequest request) {
        if (!request.endTime().isAfter(request.startTime())) {
            throw new BadRequestException("Session end time must be after start time");
        }
    }

    // Appel OpenFeign à professor-service : le professeur doit exister et figurer dans subject.professorIds.
    private void verifyProfessorTeachesSubject(Long professorId, Subject subject) {
        RemoteProfessorResponse professor = professorClient.getProfessor(professorId);
        if (professor == null || professor.id() == null) {
            throw new ResourceNotFoundException("Professor not found with id " + professorId);
        }
        if (!subject.getProfessorIds().contains(professorId)) {
            throw new BadRequestException("Professor " + professor.firstName() + " " + professor.lastName()
                    + " (id " + professorId + ") is not assigned to subject " + subject.getCode());
        }
    }

    // Détecte les chevauchements horaires pour le professeur, le groupe puis la salle (excludeId permet de modifier une séance existante).
    private void checkConflicts(SessionRequest request, Long excludeId) {
        List<CourseSession> professorConflicts = courseSessionRepository.findProfessorConflicts(
                request.professorId(), request.date(), request.startTime(), request.endTime(), excludeId);
        if (!professorConflicts.isEmpty()) {
            CourseSession conflict = professorConflicts.get(0);
            throw new ConflictException("Schedule conflict: professor " + request.professorId()
                    + " already teaches session '" + conflict.getTitle() + "' (id " + conflict.getId() + ") on "
                    + conflict.getDate() + " from " + conflict.getStartTime() + " to " + conflict.getEndTime());
        }
        List<CourseSession> groupConflicts = courseSessionRepository.findGroupConflicts(
                request.groupId(), request.date(), request.startTime(), request.endTime(), excludeId);
        if (!groupConflicts.isEmpty()) {
            CourseSession conflict = groupConflicts.get(0);
            throw new ConflictException("Schedule conflict: group " + request.groupId()
                    + " already has session '" + conflict.getTitle() + "' (id " + conflict.getId() + ") on "
                    + conflict.getDate() + " from " + conflict.getStartTime() + " to " + conflict.getEndTime());
        }
        String room = blankToNull(request.room());
        if (room != null) {
            List<CourseSession> roomConflicts = courseSessionRepository.findRoomConflicts(
                    room, request.date(), request.startTime(), request.endTime(), excludeId);
            if (!roomConflicts.isEmpty()) {
                CourseSession conflict = roomConflicts.get(0);
                throw new ConflictException("Schedule conflict: room '" + room
                        + "' is already used by session '" + conflict.getTitle() + "' (id " + conflict.getId() + ") on "
                        + conflict.getDate() + " from " + conflict.getStartTime() + " to " + conflict.getEndTime());
            }
        }
    }

    private CourseSession getSession(Long id) {
        return courseSessionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found with id " + id));
    }

    private Subject getSubject(Long id) {
        return subjectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found with id " + id));
    }

    private Group getGroup(Long id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id " + id));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
