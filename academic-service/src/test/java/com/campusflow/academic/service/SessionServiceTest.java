package com.campusflow.academic.service;

import com.campusflow.academic.client.ProfessorClient;
import com.campusflow.academic.client.RemoteProfessorResponse;
import com.campusflow.academic.dto.SessionRequest;
import com.campusflow.academic.dto.SessionResponse;
import com.campusflow.academic.dto.TimetableResponse;
import com.campusflow.academic.entity.CourseSession;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.entity.Subject;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SubjectRepository;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    private static final LocalDate DATE = LocalDate.of(2027, 1, 10);
    private static final LocalTime START = LocalTime.of(8, 0);
    private static final LocalTime END = LocalTime.of(10, 0);

    @Mock
    private CourseSessionRepository courseSessionRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private GroupRepository groupRepository;
    @Mock
    private ProfessorClient professorClient;
    @InjectMocks
    private SessionService sessionService;

    private Department department() {
        return Department.builder().id(1L).code("INFO").name("Informatique").build();
    }

    private SchoolClass schoolClass(Long id, String name, String level) {
        return SchoolClass.builder().id(id).name(name).level(level).department(department()).build();
    }

    private Group group(Long id, String name, SchoolClass schoolClass) {
        return Group.builder().id(id).name(name).capacity(30).schoolClass(schoolClass).build();
    }

    private Group defaultGroup(Long id, String name) {
        return group(id, name, schoolClass(1L, "L2 Informatique", "L2"));
    }

    private Subject subject(Long id, String code, String name, Set<Long> professorIds) {
        return Subject.builder().id(id).code(code).name(name).credits(6).department(department())
                .professorIds(new LinkedHashSet<>(professorIds)).build();
    }

    private RemoteProfessorResponse professor(Long id, String firstName, String lastName) {
        return new RemoteProfessorResponse(id, "EMP" + id, firstName, lastName, "prof@campusflow.com", "+33611111111", 1L, Set.of(1L));
    }

    private CourseSession session(Long id, String title, Subject subject, Group group, Long professorId, String room,
                                  LocalDate date, LocalTime start, LocalTime end) {
        return CourseSession.builder().id(id).title(title).subject(subject).group(group).professorId(professorId)
                .room(room).date(date).startTime(start).endTime(end).build();
    }

    private SessionRequest request(String title, Long subjectId, Long groupId, Long professorId, String room,
                                   LocalTime start, LocalTime end) {
        return new SessionRequest(title, subjectId, groupId, professorId, room, DATE, start, end);
    }

    @Test
    void createTrimsFieldsAndChecksAllConflicts() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(group1));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));
        when(courseSessionRepository.save(any(CourseSession.class))).thenAnswer(invocation -> {
            CourseSession saved = invocation.getArgument(0);
            saved.setId(5L);
            return saved;
        });

        SessionResponse response = sessionService.create(request("  Seance 5  ", 1L, 1L, 1L, " A101 ", START, END));

        assertEquals(5L, response.id());
        assertEquals("Seance 5", response.title());
        assertEquals(1L, response.subjectId());
        assertEquals("SPRING", response.subjectCode());
        assertEquals("Java EE & Spring Boot", response.subjectName());
        assertEquals(1L, response.groupId());
        assertEquals("L2-INFO-A", response.groupName());
        assertEquals(1L, response.professorId());
        assertEquals("A101", response.room());
        assertEquals(DATE, response.date());
        assertEquals(START, response.startTime());
        assertEquals(END, response.endTime());

        verify(courseSessionRepository).findProfessorConflicts(1L, DATE, START, END, null);
        verify(courseSessionRepository).findGroupConflicts(1L, DATE, START, END, null);
        verify(courseSessionRepository).findRoomConflicts("A101", DATE, START, END, null);
    }

    @Test
    void createBlankRoomStoresNullAndSkipsRoomConflictCheck() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(defaultGroup(1L, "L2-INFO-A")));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));
        when(courseSessionRepository.save(any(CourseSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SessionResponse response = sessionService.create(request("Seance 5", 1L, 1L, 1L, "   ", START, END));

        assertNull(response.room());
        verify(courseSessionRepository, never()).findRoomConflicts(any(), any(), any(), any(), any());
    }

    @Test
    void createRejectsEndTimeNotAfterStartTime() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(defaultGroup(1L, "L2-INFO-A")));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));

        BadRequestException sameTime = assertThrows(BadRequestException.class,
                () -> sessionService.create(request("Seance", 1L, 1L, 1L, "A101", START, START)));
        assertEquals("Session end time must be after start time", sameTime.getMessage());

        BadRequestException reversed = assertThrows(BadRequestException.class,
                () -> sessionService.create(request("Seance", 1L, 1L, 1L, "A101", END, START)));
        assertEquals("Session end time must be after start time", reversed.getMessage());

        verify(courseSessionRepository, never()).save(any());
        verify(courseSessionRepository, never()).findProfessorConflicts(any(), any(), any(), any(), any());
    }

    @Test
    void createRejectsUnknownSubjectAndUnknownGroup() {
        when(subjectRepository.findById(99L)).thenReturn(Optional.empty());
        ResourceNotFoundException subjectEx = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.create(request("Seance", 99L, 1L, 1L, null, START, END)));
        assertEquals("Subject not found with id 99", subjectEx.getMessage());
        verifyNoInteractions(groupRepository, professorClient);

        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(98L)).thenReturn(Optional.empty());
        ResourceNotFoundException groupEx = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.create(request("Seance", 1L, 98L, 1L, null, START, END)));
        assertEquals("Group not found with id 98", groupEx.getMessage());
        verifyNoInteractions(professorClient);
    }

    @Test
    void createRejectsUnknownProfessor() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(defaultGroup(1L, "L2-INFO-A")));
        when(professorClient.getProfessor(9L)).thenReturn(null);
        when(professorClient.getProfessor(8L)).thenReturn(new RemoteProfessorResponse(null, null, null, null, null, null, null, null));

        ResourceNotFoundException nullProf = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.create(request("Seance", 1L, 1L, 9L, null, START, END)));
        assertEquals("Professor not found with id 9", nullProf.getMessage());

        ResourceNotFoundException emptyProf = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.create(request("Seance", 1L, 1L, 8L, null, START, END)));
        assertEquals("Professor not found with id 8", emptyProf.getMessage());
    }

    @Test
    void createRejectsProfessorNotAssignedToSubject() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(defaultGroup(1L, "L2-INFO-A")));
        when(professorClient.getProfessor(2L)).thenReturn(professor(2L, "Karim", "Benali"));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> sessionService.create(request("Seance", 1L, 1L, 2L, "A101", START, END)));
        assertEquals("Professor Karim Benali (id 2) is not assigned to subject SPRING", ex.getMessage());
        verify(courseSessionRepository, never()).save(any());
    }

    @Test
    void createRejectsProfessorGroupAndRoomConflicts() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(group1));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));

        CourseSession existingProf = session(7L, "Existing Prof", spring, group1, 1L, "A101", DATE, START, END);
        CourseSession existingGroup = session(8L, "Existing Group", spring, group1, 1L, "A101", DATE, START, END);
        CourseSession existingRoom = session(9L, "Existing Room", spring, group1, 1L, "A101", DATE, START, END);
        when(courseSessionRepository.findProfessorConflicts(1L, DATE, START, END, null))
                .thenReturn(List.of(existingProf), List.of(), List.of());
        when(courseSessionRepository.findGroupConflicts(1L, DATE, START, END, null))
                .thenReturn(List.of(existingGroup), List.of());
        when(courseSessionRepository.findRoomConflicts("A101", DATE, START, END, null))
                .thenReturn(List.of(existingRoom));

        ConflictException profEx = assertThrows(ConflictException.class,
                () -> sessionService.create(request("New", 1L, 1L, 1L, "A101", START, END)));
        assertTrue(profEx.getMessage().startsWith("Schedule conflict: professor 1"));
        assertTrue(profEx.getMessage().contains("Existing Prof"));
        assertTrue(profEx.getMessage().contains("(id 7)"));
        verify(courseSessionRepository, never()).findGroupConflicts(any(), any(), any(), any(), any());

        ConflictException groupEx = assertThrows(ConflictException.class,
                () -> sessionService.create(request("New", 1L, 1L, 1L, "A101", START, END)));
        assertTrue(groupEx.getMessage().startsWith("Schedule conflict: group 1"));
        assertTrue(groupEx.getMessage().contains("Existing Group"));
        verify(courseSessionRepository, never()).findRoomConflicts(any(), any(), any(), any(), any());

        ConflictException roomEx = assertThrows(ConflictException.class,
                () -> sessionService.create(request("New", 1L, 1L, 1L, "A101", START, END)));
        assertTrue(roomEx.getMessage().startsWith("Schedule conflict: room 'A101'"));
        assertTrue(roomEx.getMessage().contains("(id 9)"));
        verify(courseSessionRepository, never()).save(any());
    }

    @Test
    void updateExcludesCurrentSessionFromConflictCheckAndAppliesChanges() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        Group group2 = defaultGroup(2L, "L2-INFO-B");
        CourseSession existing = session(3L, "Old title", spring, group1, 1L, "B202",
                LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), LocalTime.of(12, 0));
        when(courseSessionRepository.findById(3L)).thenReturn(Optional.of(existing));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(2L)).thenReturn(Optional.of(group2));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));
        when(courseSessionRepository.save(existing)).thenReturn(existing);

        SessionResponse response = sessionService.update(3L, request(" Updated ", 1L, 2L, 1L, " C303 ", START, END));

        assertEquals(3L, response.id());
        assertEquals("Updated", response.title());
        assertEquals(2L, response.groupId());
        assertEquals("L2-INFO-B", response.groupName());
        assertEquals("C303", response.room());
        assertEquals(DATE, response.date());
        verify(courseSessionRepository).findProfessorConflicts(1L, DATE, START, END, 3L);
        verify(courseSessionRepository).findGroupConflicts(2L, DATE, START, END, 3L);
        verify(courseSessionRepository).findRoomConflicts("C303", DATE, START, END, 3L);
        verify(courseSessionRepository).save(existing);
    }

    @Test
    void updateRejectsConflictsAndUnknownSession() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        CourseSession existing = session(3L, "Old title", spring, group1, 1L, "A101", DATE, START, END);
        CourseSession conflicting = session(4L, "Other session", spring, group1, 1L, "A101", DATE, START, END);
        when(courseSessionRepository.findById(3L)).thenReturn(Optional.of(existing));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(group1));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));
        when(courseSessionRepository.findProfessorConflicts(1L, DATE, START, END, 3L)).thenReturn(List.of(conflicting));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> sessionService.update(3L, request("Updated", 1L, 1L, 1L, "A101", START, END)));
        assertTrue(ex.getMessage().contains("professor 1"));
        verify(courseSessionRepository, never()).save(any());

        when(courseSessionRepository.findById(999L)).thenReturn(Optional.empty());
        ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.update(999L, request("Updated", 1L, 1L, 1L, "A101", START, END)));
        assertEquals("Session not found with id 999", notFound.getMessage());
    }

    @Test
    void deleteRemovesExistingSessionAndRejectsUnknownId() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        CourseSession existing = session(4L, "Session", spring, defaultGroup(1L, "L2-INFO-A"), 1L, "A101", DATE, START, END);
        when(courseSessionRepository.findById(4L)).thenReturn(Optional.of(existing));
        when(courseSessionRepository.findById(404L)).thenReturn(Optional.empty());

        sessionService.delete(4L);
        verify(courseSessionRepository).delete(existing);

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> sessionService.delete(404L));
        assertEquals("Session not found with id 404", ex.getMessage());
    }

    @Test
    void findByIdReturnsSessionOrThrowsNotFound() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        CourseSession existing = session(1L, "Seance 1", spring, defaultGroup(1L, "L2-INFO-A"), 1L, "A101", DATE, START, END);
        when(courseSessionRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(courseSessionRepository.findById(999L)).thenReturn(Optional.empty());

        SessionResponse response = sessionService.findById(1L);
        assertEquals("Seance 1", response.title());
        assertEquals("L2-INFO-A", response.groupName());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> sessionService.findById(999L));
        assertEquals("Session not found with id 999", ex.getMessage());
    }

    @Test
    void findAllFiltersByProfessorGroupAndSubject() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Subject dba = subject(2L, "DBA", "Bases de donnees avancees", Set.of(2L));
        Subject res = subject(3L, "RES", "Reseaux et Securite", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        Group group2 = defaultGroup(2L, "L2-INFO-B");
        CourseSession s1 = session(1L, "S1", spring, group1, 1L, "A101", LocalDate.of(2026, 12, 14), START, END);
        CourseSession s3 = session(3L, "S3", dba, group2, 2L, "B202", LocalDate.of(2026, 12, 15), START, END);
        CourseSession s4 = session(4L, "S4", res, group1, 1L, "C303", LocalDate.of(2026, 12, 18), START, END);
        when(courseSessionRepository.findAllByOrderByDateAscStartTimeAsc()).thenReturn(List.of(s1, s3, s4));

        assertEquals(3, sessionService.findAll(null, null, null).size());
        assertEquals(List.of(1L, 4L), sessionService.findAll(1L, null, null).stream().map(SessionResponse::id).toList());
        assertEquals(List.of(3L), sessionService.findAll(null, 2L, null).stream().map(SessionResponse::id).toList());
        assertEquals(List.of(3L), sessionService.findAll(null, null, 2L).stream().map(SessionResponse::id).toList());
        assertEquals(List.of(4L), sessionService.findAll(1L, 1L, 3L).stream().map(SessionResponse::id).toList());
    }

    @Test
    void findByProfessorGroupAndSubjectDelegateToRepositories() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        CourseSession s1 = session(1L, "S1", spring, defaultGroup(1L, "L2-INFO-A"), 1L, "A101", DATE, START, END);
        when(courseSessionRepository.findByProfessorIdOrderByDateAscStartTimeAsc(1L)).thenReturn(List.of(s1));
        when(courseSessionRepository.findByGroupIdOrderByDateAscStartTimeAsc(1L)).thenReturn(List.of(s1));
        when(courseSessionRepository.findBySubjectIdOrderByDateAscStartTimeAsc(1L)).thenReturn(List.of(s1));

        assertEquals(1, sessionService.findByProfessor(1L).size());
        assertEquals(1, sessionService.findByGroup(1L).size());
        assertEquals(1, sessionService.findBySubject(1L).size());
        verify(courseSessionRepository).findByProfessorIdOrderByDateAscStartTimeAsc(eq(1L));
        verify(courseSessionRepository).findByGroupIdOrderByDateAscStartTimeAsc(eq(1L));
        verify(courseSessionRepository).findBySubjectIdOrderByDateAscStartTimeAsc(eq(1L));
    }

    @Test
    void createCapturesSavedEntityWithSnapshotValues() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(spring));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(defaultGroup(1L, "L2-INFO-A")));
        when(professorClient.getProfessor(1L)).thenReturn(professor(1L, "Sophie", "Martin"));
        when(courseSessionRepository.save(any(CourseSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        sessionService.create(request("Session", 1L, 1L, 1L, " A101 ", START, END));

        ArgumentCaptor<CourseSession> captor = ArgumentCaptor.forClass(CourseSession.class);
        verify(courseSessionRepository).save(captor.capture());
        CourseSession saved = captor.getValue();
        assertEquals("Session", saved.getTitle());
        assertEquals("A101", saved.getRoom());
        assertEquals(1L, saved.getProfessorId());
        assertEquals(spring, saved.getSubject());
        assertEquals("L2-INFO-A", saved.getGroup().getName());
    }

    @Test
    void timetableGroupsSessionsByDayInChronologicalOrder() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        LocalDate monday = LocalDate.of(2026, 12, 14);
        LocalDate wednesday = LocalDate.of(2026, 12, 16);
        CourseSession s1 = session(1L, "S1", spring, group1, 1L, "A101", monday, START, END);
        CourseSession s2 = session(2L, "S2", spring, group1, 1L, "A101", monday, LocalTime.of(14, 0), LocalTime.of(16, 0));
        CourseSession s3 = session(3L, "S3", spring, group1, 1L, "A101", wednesday, START, END);
        when(groupRepository.findById(1L)).thenReturn(Optional.of(group1));
        when(courseSessionRepository.findTimetable(1L, null, monday, wednesday)).thenReturn(List.of(s1, s2, s3));

        TimetableResponse response = sessionService.timetable(1L, null, monday, wednesday);

        assertEquals(1L, response.groupId());
        assertEquals("L2-INFO-A", response.groupName());
        assertNull(response.professorId());
        assertEquals(monday, response.from());
        assertEquals(wednesday, response.to());
        assertEquals(3, response.totalSessions());
        assertEquals(2, response.days().size());
        assertEquals(monday, response.days().get(0).date());
        assertEquals("MONDAY", response.days().get(0).dayOfWeek());
        assertEquals(List.of(1L, 2L), response.days().get(0).sessions().stream().map(SessionResponse::id).toList());
        assertEquals(wednesday, response.days().get(1).date());
        assertEquals("WEDNESDAY", response.days().get(1).dayOfWeek());
        assertEquals(List.of(3L), response.days().get(1).sessions().stream().map(SessionResponse::id).toList());
        verify(courseSessionRepository).findTimetable(1L, null, monday, wednesday);
    }

    @Test
    void timetableByProfessorWithoutGroupLeavesGroupNameNull() {
        Subject spring = subject(1L, "SPRING", "Java EE & Spring Boot", Set.of(1L));
        Group group1 = defaultGroup(1L, "L2-INFO-A");
        LocalDate monday = LocalDate.of(2026, 12, 14);
        CourseSession s1 = session(1L, "S1", spring, group1, 1L, "A101", monday, START, END);
        when(courseSessionRepository.findTimetable(null, 1L, null, null)).thenReturn(List.of(s1));

        TimetableResponse response = sessionService.timetable(null, 1L, null, null);

        assertNull(response.groupId());
        assertNull(response.groupName());
        assertEquals(1L, response.professorId());
        assertEquals(1, response.totalSessions());
        assertEquals(1, response.days().size());
        assertEquals("MONDAY", response.days().get(0).dayOfWeek());
        assertEquals(1L, response.days().get(0).sessions().get(0).id());
        verifyNoInteractions(groupRepository);
    }

    @Test
    void timetableRejectsMissingGroupAndProfessor() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> sessionService.timetable(null, null, null, null));
        assertEquals("At least one of groupId or professorId is required for a timetable", ex.getMessage());
        verifyNoInteractions(groupRepository, courseSessionRepository);
    }

    @Test
    void timetableRejectsInvalidDateRangeAndUnknownGroup() {
        LocalDate from = LocalDate.of(2026, 12, 18);
        LocalDate to = LocalDate.of(2026, 12, 14);
        BadRequestException rangeEx = assertThrows(BadRequestException.class,
                () -> sessionService.timetable(1L, null, from, to));
        assertEquals("Timetable start date must not be after end date", rangeEx.getMessage());
        verifyNoInteractions(groupRepository, courseSessionRepository);

        when(groupRepository.findById(99L)).thenReturn(Optional.empty());
        ResourceNotFoundException groupEx = assertThrows(ResourceNotFoundException.class,
                () -> sessionService.timetable(99L, null, null, null));
        assertEquals("Group not found with id 99", groupEx.getMessage());
        verifyNoInteractions(courseSessionRepository);
    }
}
