package com.campusflow.student.service;

import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.security.SecurityUtils;
import com.campusflow.student.client.AcademicClient;
import com.campusflow.student.client.RemoteGroupResponse;
import com.campusflow.student.dto.AssignGroupRequest;
import com.campusflow.student.dto.StudentRequest;
import com.campusflow.student.dto.StudentResponse;
import com.campusflow.student.entity.Student;
import com.campusflow.student.repository.StudentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudentServiceTest {

    private static final LocalDate BIRTH_DATE = LocalDate.of(2004, 3, 12);

    @Mock
    private StudentRepository studentRepository;
    @Mock
    private AcademicClient academicClient;
    @InjectMocks
    private StudentService studentService;

    private Student student(Long id, String number, String firstName, String lastName, String email, Long groupId) {
        return Student.builder()
                .id(id)
                .studentNumber(number)
                .firstName(firstName)
                .lastName(lastName)
                .email(email)
                .phone("+33601020304")
                .dateOfBirth(BIRTH_DATE)
                .groupId(groupId)
                .build();
    }

    private RemoteGroupResponse group(Long id) {
        return new RemoteGroupResponse(id, "L2-INFO-A", 1L, "L2 Informatique");
    }

    private StudentRequest request(String number, String email, Long groupId) {
        return new StudentRequest(number, " Alice ", " Dupont ", email, " +33601020304 ", BIRTH_DATE, groupId);
    }

    private AuthenticatedUser user(String role, Long studentId) {
        return new AuthenticatedUser(4L, "user@campusflow.com", role, studentId, null);
    }

    @Test
    void createNormalizesFieldsAndVerifiesGroupExistence() {
        when(studentRepository.existsByEmailIgnoreCase("alice.new@campusflow.com")).thenReturn(false);
        when(studentRepository.existsByStudentNumberIgnoreCase("ETU100")).thenReturn(false);
        when(academicClient.getGroup(1L)).thenReturn(group(1L));
        when(studentRepository.save(any(Student.class))).thenAnswer(invocation -> {
            Student saved = invocation.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        StudentResponse response = studentService.create(
                request(" etu100 ", " Alice.New@CampusFlow.com ", 1L));

        assertEquals(10L, response.id());
        assertEquals("ETU100", response.studentNumber());
        assertEquals("Alice", response.firstName());
        assertEquals("Dupont", response.lastName());
        assertEquals("alice.new@campusflow.com", response.email());
        assertEquals("+33601020304", response.phone());
        assertEquals(1L, response.groupId());
        verify(academicClient).getGroup(1L);
    }

    @Test
    void createWithoutGroupSkipsGroupVerificationAndBlankPhoneBecomesNull() {
        when(studentRepository.existsByEmailIgnoreCase("nogroup@campusflow.com")).thenReturn(false);
        when(studentRepository.existsByStudentNumberIgnoreCase("ETU101")).thenReturn(false);
        when(studentRepository.save(any(Student.class))).thenAnswer(invocation -> invocation.getArgument(0));

        StudentResponse response = studentService.create(
                new StudentRequest("ETU101", "No", "Group", "nogroup@campusflow.com", "   ", BIRTH_DATE, null));

        assertNull(response.groupId());
        assertNull(response.phone());
        verifyNoInteractions(academicClient);
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(studentRepository.existsByEmailIgnoreCase("alice.dupont@campusflow.com")).thenReturn(true);
        StudentRequest request = request("ETU200", "alice.dupont@campusflow.com", 1L);

        ConflictException ex = assertThrows(ConflictException.class, () -> studentService.create(request));
        assertTrue(ex.getMessage().contains("email"));
        verify(studentRepository, never()).save(any());
        verifyNoInteractions(academicClient);
    }

    @Test
    void createRejectsDuplicateStudentNumber() {
        when(studentRepository.existsByEmailIgnoreCase("new.number@campusflow.com")).thenReturn(false);
        when(studentRepository.existsByStudentNumberIgnoreCase("ETU001")).thenReturn(true);
        StudentRequest request = request("etu001", "new.number@campusflow.com", 1L);

        ConflictException ex = assertThrows(ConflictException.class, () -> studentService.create(request));
        assertTrue(ex.getMessage().contains("number"));
        verify(studentRepository, never()).save(any());
    }

    @Test
    void createRejectsUnknownGroupWhenAcademicServiceReturnsNull() {
        when(studentRepository.existsByEmailIgnoreCase("ghost.group@campusflow.com")).thenReturn(false);
        when(studentRepository.existsByStudentNumberIgnoreCase("ETU300")).thenReturn(false);
        when(academicClient.getGroup(5L)).thenReturn(null);
        StudentRequest request = request("ETU300", "ghost.group@campusflow.com", 5L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> studentService.create(request));
        assertEquals("Group does not exist with id 5", ex.getMessage());
        verify(studentRepository, never()).save(any());
    }

    @Test
    void createRejectsGroupWithoutIdentifier() {
        when(studentRepository.existsByEmailIgnoreCase("ghost.group@campusflow.com")).thenReturn(false);
        when(studentRepository.existsByStudentNumberIgnoreCase("ETU301")).thenReturn(false);
        when(academicClient.getGroup(6L)).thenReturn(new RemoteGroupResponse(null, "X", null, null));
        StudentRequest request = request("ETU301", "ghost.group@campusflow.com", 6L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> studentService.create(request));
        assertEquals("Group does not exist with id 6", ex.getMessage());
    }

    @Test
    void findByIdRestrictsStudentsToTheirOwnRecord() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(user("STUDENT", 2L));
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> studentService.findById(1L));
            assertEquals("A student can only consult their own information", ex.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(user("STUDENT", null));
            assertThrows(ForbiddenException.class, () -> studentService.findById(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(user("STUDENT", 1L));
            assertEquals("Alice", studentService.findById(1L).firstName());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
            assertEquals(1L, studentService.findById(1L).id());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(2L, "prof@campusflow.com", "PROFESSOR", null, 1L));
            assertEquals(1L, studentService.findById(1L).id());
        }
    }

    @Test
    void findByIdThrowsNotFoundForUnknownStudent() {
        when(studentRepository.findById(999L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
            ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> studentService.findById(999L));
            assertEquals("Student not found with id 999", ex.getMessage());
        }
    }

    @Test
    void updateAllowsKeepingSameEmailAndNumberWithoutDuplicateCheck() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(studentRepository.save(alice)).thenReturn(alice);

        StudentResponse response = studentService.update(1L,
                new StudentRequest("etu001", " Alicia ", " Martin ", "ALICE.DUPONT@campusflow.com", "", LocalDate.of(2004, 4, 1), 1L));

        assertEquals("ETU001", response.studentNumber());
        assertEquals("Alicia", response.firstName());
        assertEquals("Martin", response.lastName());
        assertEquals("alice.dupont@campusflow.com", response.email());
        assertNull(response.phone());
        assertEquals(LocalDate.of(2004, 4, 1), response.dateOfBirth());
        verify(studentRepository, never()).existsByEmailIgnoreCase(any());
        verify(studentRepository, never()).existsByStudentNumberIgnoreCase(any());
        verifyNoInteractions(academicClient);
    }

    @Test
    void updateRejectsDuplicateEmailOrNumberOfAnotherStudent() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(studentRepository.existsByEmailIgnoreCase("taken@campusflow.com")).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> studentService.update(1L,
                new StudentRequest("ETU001", "Alice", "Dupont", "taken@campusflow.com", null, BIRTH_DATE, 1L)));
        assertTrue(ex.getMessage().contains("email"));

        when(studentRepository.existsByStudentNumberIgnoreCase("ETU002")).thenReturn(true);
        ConflictException ex2 = assertThrows(ConflictException.class, () -> studentService.update(1L,
                new StudentRequest("etu002", "Alice", "Dupont", "alice.dupont@campusflow.com", null, BIRTH_DATE, 1L)));
        assertTrue(ex2.getMessage().contains("number"));
        verify(studentRepository, never()).save(any());
        verify(studentRepository, never()).existsByEmailIgnoreCase("alice.dupont@campusflow.com");
    }

    @Test
    void updateVerifiesNewGroupAndRejectsUnknownOne() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(academicClient.getGroup(2L)).thenReturn(group(2L));
        when(studentRepository.save(alice)).thenReturn(alice);

        StudentResponse response = studentService.update(1L,
                new StudentRequest("ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", null, BIRTH_DATE, 2L));
        assertEquals(2L, response.groupId());
        verify(academicClient).getGroup(2L);

        when(academicClient.getGroup(99L)).thenReturn(null);
        BadRequestException ex = assertThrows(BadRequestException.class, () -> studentService.update(1L,
                new StudentRequest("ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", null, BIRTH_DATE, 99L)));
        assertEquals("Group does not exist with id 99", ex.getMessage());
    }

    @Test
    void updateUnknownStudentThrowsNotFound() {
        when(studentRepository.findById(999L)).thenReturn(Optional.empty());
        StudentRequest request = request("ETU999", "unknown@campusflow.com", null);

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> studentService.update(999L, request));
        assertEquals("Student not found with id 999", ex.getMessage());
    }

    @Test
    void assignGroupVerifiesGroupAndPersistsChange() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(academicClient.getGroup(2L)).thenReturn(group(2L));
        when(studentRepository.save(alice)).thenReturn(alice);

        StudentResponse response = studentService.assignGroup(1L, new AssignGroupRequest(2L));
        assertEquals(2L, response.groupId());
        verify(academicClient).getGroup(2L);

        when(academicClient.getGroup(99L)).thenReturn(null);
        BadRequestException ex = assertThrows(BadRequestException.class, () -> studentService.assignGroup(1L, new AssignGroupRequest(99L)));
        assertEquals("Group does not exist with id 99", ex.getMessage());

        when(studentRepository.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> studentService.assignGroup(404L, new AssignGroupRequest(2L)));
    }

    @Test
    void deleteRemovesStudentAndRejectsUnknownId() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        when(studentRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(studentRepository.findById(404L)).thenReturn(Optional.empty());

        studentService.delete(1L);
        verify(studentRepository).delete(alice);

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> studentService.delete(404L));
        assertEquals("Student not found with id 404", ex.getMessage());
    }

    @Test
    void findByGroupReturnsStudentsOrderedByRepository() {
        when(studentRepository.findByGroupIdOrderByLastNameAscFirstNameAsc(1L)).thenReturn(List.of(
                student(2L, "ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", 1L),
                student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L)));

        List<StudentResponse> students = studentService.findByGroup(1L);

        assertEquals(2, students.size());
        assertEquals("Benali", students.get(0).lastName());
        assertEquals("Dupont", students.get(1).lastName());
    }

    @Test
    void searchWithoutClassNameDelegatesToRepositorySearch() {
        when(studentRepository.search("dup", 1L)).thenReturn(List.of(
                student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L)));

        List<StudentResponse> students = studentService.search(" dup ", 1L, null);

        assertEquals(1, students.size());
        assertEquals("Alice", students.get(0).firstName());
        verify(studentRepository).search("dup", 1L);
        verifyNoInteractions(academicClient);

        studentService.search("   ", null, "  ");
        verify(studentRepository).search(null, null);
    }

    @Test
    void searchWithClassNameResolvesGroupsAndFiltersByName() {
        Student alice = student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L);
        Student omar = student(4L, "ETU004", "Omar", "Haddad", "omar.haddad@campusflow.com", 2L);
        when(academicClient.searchGroups("L2 Informatique")).thenReturn(List.of(group(1L), group(2L)));
        when(studentRepository.findByGroupIdInOrderByLastNameAscFirstNameAsc(List.of(1L, 2L))).thenReturn(List.of(alice, omar));

        List<StudentResponse> all = studentService.search(null, null, " L2 Informatique ");
        assertEquals(2, all.size());

        List<StudentResponse> filtered = studentService.search("dup", null, "L2 Informatique");
        assertEquals(1, filtered.size());
        assertEquals("Dupont", filtered.get(0).lastName());

        List<StudentResponse> fullName = studentService.search("omar haddad", null, "L2 Informatique");
        assertEquals(1, fullName.size());
        assertEquals("Omar", fullName.get(0).firstName());
    }

    @Test
    void searchWithClassNameAndGroupIdCombinesFilters() {
        Student omar = student(4L, "ETU004", "Omar", "Haddad", "omar.haddad@campusflow.com", 2L);
        when(academicClient.searchGroups("L2")).thenReturn(List.of(group(1L), group(2L)));
        when(studentRepository.findByGroupIdInOrderByLastNameAscFirstNameAsc(List.of(2L))).thenReturn(List.of(omar));

        List<StudentResponse> result = studentService.search(null, 2L, "L2");
        assertEquals(1, result.size());
        assertEquals(4L, result.get(0).id());

        List<StudentResponse> empty = studentService.search(null, 3L, "L2");
        assertTrue(empty.isEmpty());
    }

    @Test
    void searchWithUnknownClassNameReturnsEmptyWithoutQueryingRepository() {
        when(academicClient.searchGroups("Unknown")).thenReturn(List.of());

        List<StudentResponse> result = studentService.search("dup", null, "Unknown");

        assertTrue(result.isEmpty());
        verify(studentRepository, never()).search(any(), any());
        verify(studentRepository, never()).findByGroupIdInOrderByLastNameAscFirstNameAsc(anyCollection());
    }

    @Test
    void findAllMapsEveryStudent() {
        when(studentRepository.findAll()).thenReturn(List.of(
                student(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L),
                student(2L, "ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", 1L)));

        List<StudentResponse> students = studentService.findAll();

        assertEquals(2, students.size());
        assertEquals("ETU001", students.get(0).studentNumber());
        assertEquals("ETU002", students.get(1).studentNumber());
    }
}
