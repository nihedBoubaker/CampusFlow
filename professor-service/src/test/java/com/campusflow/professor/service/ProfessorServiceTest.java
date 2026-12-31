package com.campusflow.professor.service;

import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.professor.client.AcademicClient;
import com.campusflow.professor.client.RemoteSubjectResponse;
import com.campusflow.professor.dto.AssignSubjectsRequest;
import com.campusflow.professor.dto.ProfessorRequest;
import com.campusflow.professor.dto.ProfessorResponse;
import com.campusflow.professor.entity.Professor;
import com.campusflow.professor.repository.ProfessorRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfessorServiceTest {

    @Mock
    private ProfessorRepository professorRepository;
    @Mock
    private AcademicClient academicClient;
    @InjectMocks
    private ProfessorService professorService;

    private Professor professor(Long id, String employeeNumber, String firstName, String lastName, String email, Set<Long> subjectIds) {
        return Professor.builder()
                .id(id)
                .employeeNumber(employeeNumber)
                .firstName(firstName)
                .lastName(lastName)
                .email(email)
                .phone("+33611111111")
                .departmentId(1L)
                .subjectIds(new LinkedHashSet<>(subjectIds))
                .build();
    }

    private ProfessorRequest request(String employeeNumber, String email, Long departmentId, String phone) {
        return new ProfessorRequest(employeeNumber, " First ", " Last ", email, phone, departmentId);
    }

    @Test
    void createNormalizesFieldsAndBlankPhone() {
        when(professorRepository.existsByEmailIgnoreCase("new.prof@campusflow.com")).thenReturn(false);
        when(professorRepository.existsByEmployeeNumberIgnoreCase("EMP100")).thenReturn(false);
        when(professorRepository.save(any(Professor.class))).thenAnswer(invocation -> {
            Professor saved = invocation.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        ProfessorResponse response = professorService.create(
                request(" emp100 ", " New.Prof@CampusFlow.com ", 1L, "   "));

        assertEquals(10L, response.id());
        assertEquals("EMP100", response.employeeNumber());
        assertEquals("First", response.firstName());
        assertEquals("Last", response.lastName());
        assertEquals("new.prof@campusflow.com", response.email());
        assertNull(response.phone());
        assertEquals(1L, response.departmentId());
        assertTrue(response.subjectIds().isEmpty());
        verifyNoInteractions(academicClient);
    }

    @Test
    void createTrimsProvidedPhone() {
        when(professorRepository.existsByEmailIgnoreCase("new.prof@campusflow.com")).thenReturn(false);
        when(professorRepository.existsByEmployeeNumberIgnoreCase("EMP101")).thenReturn(false);
        when(professorRepository.save(any(Professor.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProfessorResponse response = professorService.create(
                request("EMP101", "new.prof@campusflow.com", 2L, " +33633333333 "));

        assertEquals("+33633333333", response.phone());
        assertEquals(2L, response.departmentId());
    }

    @Test
    void createRejectsDuplicateEmailAndNumber() {
        when(professorRepository.existsByEmailIgnoreCase("sophie.martin@campusflow.com")).thenReturn(true);
        ConflictException emailEx = assertThrows(ConflictException.class,
                () -> professorService.create(request("EMP200", "sophie.martin@campusflow.com", 1L, null)));
        assertTrue(emailEx.getMessage().contains("email"));

        when(professorRepository.existsByEmailIgnoreCase("unique@campusflow.com")).thenReturn(false);
        when(professorRepository.existsByEmployeeNumberIgnoreCase("MART001")).thenReturn(true);
        ConflictException numberEx = assertThrows(ConflictException.class,
                () -> professorService.create(request("mart001", "unique@campusflow.com", 1L, null)));
        assertTrue(numberEx.getMessage().contains("number"));

        verify(professorRepository, never()).save(any());
    }

    @Test
    void findByIdReturnsProfessorOrThrowsNotFound() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L, 3L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(professorRepository.findById(999L)).thenReturn(Optional.empty());

        ProfessorResponse response = professorService.findById(1L);
        assertEquals("MART001", response.employeeNumber());
        assertEquals(Set.of(1L, 3L), response.subjectIds());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> professorService.findById(999L));
        assertEquals("Professor not found with id 999", ex.getMessage());
    }

    @Test
    void searchReturnsAllWhenNameIsBlank() {
        when(professorRepository.findAll()).thenReturn(List.of(
                professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L))));

        assertEquals(1, professorService.search(null).size());
        assertEquals(1, professorService.search("   ").size());
        verify(professorRepository, times(2)).findAll();
        verify(professorRepository, never()).searchByName(any());
    }

    @Test
    void searchByNameTrimsAndDelegates() {
        when(professorRepository.searchByName("benali")).thenReturn(List.of(
                professor(2L, "BEN001", "Karim", "Benali", "karim.benali@campusflow.com", Set.of(2L))));

        List<ProfessorResponse> result = professorService.search(" benali ");

        assertEquals(1, result.size());
        assertEquals("Karim", result.get(0).firstName());
        verify(professorRepository).searchByName("benali");
    }

    @Test
    void findByDepartmentAndSubjectDelegateToRepository() {
        when(professorRepository.findByDepartmentIdOrderByLastNameAscFirstNameAsc(1L)).thenReturn(List.of(
                professor(2L, "BEN001", "Karim", "Benali", "karim.benali@campusflow.com", Set.of(2L)),
                professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L))));
        when(professorRepository.findBySubjectId(2L)).thenReturn(List.of(
                professor(2L, "BEN001", "Karim", "Benali", "karim.benali@campusflow.com", Set.of(2L))));

        assertEquals(2, professorService.findByDepartment(1L).size());
        List<ProfessorResponse> bySubject = professorService.findBySubject(2L);
        assertEquals(1, bySubject.size());
        assertEquals("BEN001", bySubject.get(0).employeeNumber());
    }

    @Test
    void updateAllowsKeepingSameEmailAndNumberWithoutDuplicateCheck() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L, 3L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(professorRepository.save(sophie)).thenReturn(sophie);

        ProfessorResponse response = professorService.update(1L,
                new ProfessorRequest("mart001", " Sophie ", " Durand ", "SOPHIE.MARTIN@campusflow.com", "", 2L));

        assertEquals("MART001", response.employeeNumber());
        assertEquals("Sophie", response.firstName());
        assertEquals("Durand", response.lastName());
        assertEquals("sophie.martin@campusflow.com", response.email());
        assertNull(response.phone());
        assertEquals(2L, response.departmentId());
        assertEquals(Set.of(1L, 3L), response.subjectIds());
        verify(professorRepository, never()).existsByEmailIgnoreCase(any());
        verify(professorRepository, never()).existsByEmployeeNumberIgnoreCase(any());
    }

    @Test
    void updateRejectsDuplicateEmailOrNumberAndUnknownProfessor() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(professorRepository.existsByEmailIgnoreCase("taken@campusflow.com")).thenReturn(true);

        ConflictException emailEx = assertThrows(ConflictException.class, () -> professorService.update(1L,
                new ProfessorRequest("MART001", "Sophie", "Martin", "taken@campusflow.com", null, 1L)));
        assertTrue(emailEx.getMessage().contains("email"));

        when(professorRepository.existsByEmployeeNumberIgnoreCase("BEN001")).thenReturn(true);
        ConflictException numberEx = assertThrows(ConflictException.class, () -> professorService.update(1L,
                new ProfessorRequest("ben001", "Sophie", "Martin", "sophie.martin@campusflow.com", null, 1L)));
        assertTrue(numberEx.getMessage().contains("number"));
        verify(professorRepository, never()).save(any());

        when(professorRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> professorService.update(999L,
                new ProfessorRequest("X001", "A", "B", "x@campusflow.com", null, 1L)));
    }

    @Test
    void assignSubjectsVerifiesEachDistinctSubjectThroughAcademicService() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(academicClient.getSubject(2L)).thenReturn(new RemoteSubjectResponse(2L, "DBA", "Bases de donnees avancees"));
        when(academicClient.getSubject(3L)).thenReturn(new RemoteSubjectResponse(3L, "RES", "Reseaux et Securite"));
        when(professorRepository.save(sophie)).thenReturn(sophie);

        ProfessorResponse response = professorService.assignSubjects(1L, new AssignSubjectsRequest(List.of(2L, 2L, 3L)));

        assertEquals(Set.of(2L, 3L), response.subjectIds());
        verify(academicClient, times(1)).getSubject(2L);
        verify(academicClient, times(1)).getSubject(3L);
        verify(professorRepository).save(sophie);
    }

    @Test
    void assignSubjectsPropagatesUnknownSubjectAndDoesNotSave() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(academicClient.getSubject(2L)).thenReturn(new RemoteSubjectResponse(2L, "DBA", "Bases de donnees avancees"));
        when(academicClient.getSubject(99L)).thenThrow(new RemoteResourceNotFoundException("Subject not found with id 99"));

        RemoteResourceNotFoundException ex = assertThrows(RemoteResourceNotFoundException.class,
                () -> professorService.assignSubjects(1L, new AssignSubjectsRequest(List.of(2L, 99L))));

        assertEquals("Subject not found with id 99", ex.getMessage());
        verify(professorRepository, never()).save(any());
        assertEquals(Set.of(1L), sophie.getSubjectIds());
    }

    @Test
    void assignSubjectsRejectsUnknownProfessor() {
        when(professorRepository.findById(999L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> professorService.assignSubjects(999L, new AssignSubjectsRequest(List.of(1L))));
        assertEquals("Professor not found with id 999", ex.getMessage());
        verifyNoInteractions(academicClient);
    }

    @Test
    void deleteRemovesProfessorAndRejectsUnknownId() {
        Professor sophie = professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L));
        when(professorRepository.findById(1L)).thenReturn(Optional.of(sophie));
        when(professorRepository.findById(404L)).thenReturn(Optional.empty());

        professorService.delete(1L);
        verify(professorRepository).delete(sophie);

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> professorService.delete(404L));
        assertEquals("Professor not found with id 404", ex.getMessage());
    }

    @Test
    void findAllMapsEveryProfessor() {
        when(professorRepository.findAll()).thenReturn(List.of(
                professor(1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", Set.of(1L, 3L)),
                professor(2L, "BEN001", "Karim", "Benali", "karim.benali@campusflow.com", Set.of(2L))));

        List<ProfessorResponse> professors = professorService.findAll();

        assertEquals(2, professors.size());
        assertEquals("MART001", professors.get(0).employeeNumber());
        assertEquals("BEN001", professors.get(1).employeeNumber());
    }
}
