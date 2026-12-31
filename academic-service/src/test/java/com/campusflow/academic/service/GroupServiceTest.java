package com.campusflow.academic.service;

import com.campusflow.academic.client.RemoteStudentResponse;
import com.campusflow.academic.client.StudentClient;
import com.campusflow.academic.dto.GroupRequest;
import com.campusflow.academic.dto.GroupResponse;
import com.campusflow.academic.dto.GroupStudentsResponse;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SchoolClassRepository;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupServiceTest {

    @Mock
    private GroupRepository groupRepository;
    @Mock
    private SchoolClassRepository schoolClassRepository;
    @Mock
    private CourseSessionRepository courseSessionRepository;
    @Mock
    private StudentClient studentClient;
    @InjectMocks
    private GroupService groupService;

    private Department department() {
        return Department.builder().id(1L).code("INFO").name("Informatique").build();
    }

    private SchoolClass schoolClass(Long id, String name, String level) {
        return SchoolClass.builder().id(id).name(name).level(level).department(department()).build();
    }

    private Group group(Long id, String name, int capacity, SchoolClass schoolClass) {
        return Group.builder().id(id).name(name).capacity(capacity).schoolClass(schoolClass).build();
    }

    private RemoteStudentResponse student(Long id, String number, String firstName, String lastName) {
        return new RemoteStudentResponse(id, number, firstName, lastName, number.toLowerCase() + "@campusflow.com",
                "+33601020304", LocalDate.of(2004, 3, 12), 1L);
    }

    @Test
    void createTrimsNameAndVerifiesClass() {
        SchoolClass l2 = schoolClass(1L, "L2 Informatique", "L2");
        when(schoolClassRepository.findById(1L)).thenReturn(Optional.of(l2));
        when(groupRepository.existsByNameIgnoreCaseAndSchoolClassId("L2-INFO-C", 1L)).thenReturn(false);
        when(groupRepository.save(any(Group.class))).thenAnswer(invocation -> {
            Group saved = invocation.getArgument(0);
            saved.setId(4L);
            return saved;
        });

        GroupResponse response = groupService.create(new GroupRequest(" L2-INFO-C ", 30, 1L));

        assertEquals(4L, response.id());
        assertEquals("L2-INFO-C", response.name());
        assertEquals(30, response.capacity());
        assertEquals(1L, response.classId());
        assertEquals("L2 Informatique", response.className());
        assertEquals("L2", response.classLevel());
        assertEquals(1L, response.departmentId());
    }

    @Test
    void createRejectsUnknownClassAndDuplicateName() {
        when(schoolClassRepository.findById(9L)).thenReturn(Optional.empty());
        ResourceNotFoundException classEx = assertThrows(ResourceNotFoundException.class,
                () -> groupService.create(new GroupRequest("GROUP", 20, 9L)));
        assertEquals("Class not found with id 9", classEx.getMessage());

        when(schoolClassRepository.findById(1L)).thenReturn(Optional.of(schoolClass(1L, "L2 Informatique", "L2")));
        when(groupRepository.existsByNameIgnoreCaseAndSchoolClassId("L2-INFO-A", 1L)).thenReturn(true);
        ConflictException dupEx = assertThrows(ConflictException.class,
                () -> groupService.create(new GroupRequest(" L2-INFO-A ", 30, 1L)));
        assertEquals("A group named 'L2-INFO-A' already exists in this class", dupEx.getMessage());
        verify(groupRepository, never()).save(any());
    }

    @Test
    void updateSameNameInSameClassSkipsDuplicateCheck() {
        SchoolClass l2 = schoolClass(1L, "L2 Informatique", "L2");
        Group existing = group(1L, "L2-INFO-A", 30, l2);
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(schoolClassRepository.findById(1L)).thenReturn(Optional.of(l2));
        when(groupRepository.save(existing)).thenReturn(existing);

        GroupResponse response = groupService.update(1L, new GroupRequest(" l2-info-a ", 35, 1L));

        assertEquals("l2-info-a", response.name());
        assertEquals(35, response.capacity());
        verify(groupRepository, never()).existsByNameIgnoreCaseAndSchoolClassId(any(), any());
    }

    @Test
    void updateDetectsNameCollisionInSameOrOtherClass() {
        SchoolClass l2 = schoolClass(1L, "L2 Informatique", "L2");
        SchoolClass l3 = schoolClass(2L, "L3 Informatique", "L3");
        Group existing = group(1L, "L2-INFO-A", 30, l2);
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(schoolClassRepository.findById(1L)).thenReturn(Optional.of(l2));
        when(groupRepository.existsByNameIgnoreCaseAndSchoolClassId("L2-INFO-B", 1L)).thenReturn(true);

        ConflictException sameClass = assertThrows(ConflictException.class,
                () -> groupService.update(1L, new GroupRequest("L2-INFO-B", 30, 1L)));
        assertEquals("A group named 'L2-INFO-B' already exists in this class", sameClass.getMessage());

        when(schoolClassRepository.findById(2L)).thenReturn(Optional.of(l3));
        when(groupRepository.existsByNameIgnoreCaseAndSchoolClassId("L2-INFO-A", 2L)).thenReturn(true);
        ConflictException otherClass = assertThrows(ConflictException.class,
                () -> groupService.update(1L, new GroupRequest("L2-INFO-A", 30, 2L)));
        assertTrue(otherClass.getMessage().contains("already exists in this class"));
        verify(groupRepository, never()).save(any());
    }

    @Test
    void updateRejectsUnknownGroupAndUnknownClass() {
        when(groupRepository.findById(999L)).thenReturn(Optional.empty());
        ResourceNotFoundException groupEx = assertThrows(ResourceNotFoundException.class,
                () -> groupService.update(999L, new GroupRequest("GROUP", 20, 1L)));
        assertEquals("Group not found with id 999", groupEx.getMessage());

        Group existing = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(schoolClassRepository.findById(9L)).thenReturn(Optional.empty());
        ResourceNotFoundException classEx = assertThrows(ResourceNotFoundException.class,
                () -> groupService.update(1L, new GroupRequest("GROUP", 20, 9L)));
        assertEquals("Class not found with id 9", classEx.getMessage());
    }

    @Test
    void deleteRejectsGroupWithScheduledSessions() {
        Group existing = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(courseSessionRepository.existsByGroupId(1L)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> groupService.delete(1L));
        assertEquals("Group cannot be deleted because course sessions are scheduled for it", ex.getMessage());
        verifyNoInteractions(studentClient);
        verify(groupRepository, never()).delete(any());
    }

    @Test
    void deleteRejectsGroupWithAssignedStudents() {
        Group existing = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(courseSessionRepository.existsByGroupId(1L)).thenReturn(false);
        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                student(1L, "ETU001", "Alice", "Dupont"),
                student(2L, "ETU002", "Yassine", "Benali")));

        ConflictException ex = assertThrows(ConflictException.class, () -> groupService.delete(1L));
        assertEquals("Group cannot be deleted because 2 student(s) are assigned to it", ex.getMessage());
        verify(groupRepository, never()).delete(any());
    }

    @Test
    void deleteRemovesEmptyGroupAndRejectsUnknownGroup() {
        Group existing = group(4L, "L2-INFO-C", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(4L)).thenReturn(Optional.of(existing));
        when(courseSessionRepository.existsByGroupId(4L)).thenReturn(false);
        when(studentClient.getStudentsByGroup(4L)).thenReturn(List.of());

        groupService.delete(4L);
        verify(groupRepository).delete(existing);

        when(groupRepository.findById(404L)).thenReturn(Optional.empty());
        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> groupService.delete(404L));
        assertEquals("Group not found with id 404", ex.getMessage());
    }

    @Test
    void getStudentsReturnsGroupInformationAndMembers() {
        Group existing = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                student(1L, "ETU001", "Alice", "Dupont"),
                student(2L, "ETU002", "Yassine", "Benali"),
                student(3L, "ETU003", "Chloe", "Martin")));

        GroupStudentsResponse response = groupService.getStudents(1L);

        assertEquals(1L, response.groupId());
        assertEquals("L2-INFO-A", response.groupName());
        assertEquals("L2 Informatique", response.className());
        assertEquals(3, response.studentCount());
        assertEquals(3, response.students().size());
        assertEquals("ETU001", response.students().get(0).studentNumber());
    }

    @Test
    void getStudentsRejectsUnknownGroupWithoutCallingStudentService() {
        when(groupRepository.findById(999L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> groupService.getStudents(999L));
        assertEquals("Group not found with id 999", ex.getMessage());
        verifyNoInteractions(studentClient);
    }

    @Test
    void findAllAppliesClassNameClassIdAndNameSorting() {
        Group a = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        Group b = group(2L, "L2-INFO-B", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findAll()).thenReturn(List.of(b, a));
        when(groupRepository.findBySchoolClassIdOrderByNameAsc(1L)).thenReturn(List.of(a, b));
        when(groupRepository.searchByClassName("L2")).thenReturn(List.of(a, b));

        List<GroupResponse> all = groupService.findAll(null, null);
        assertEquals(List.of("L2-INFO-A", "L2-INFO-B"), all.stream().map(GroupResponse::name).toList());

        List<GroupResponse> byClass = groupService.findAll(1L, null);
        assertEquals(2, byClass.size());
        verify(groupRepository).findBySchoolClassIdOrderByNameAsc(1L);

        List<GroupResponse> byClassName = groupService.findAll(null, " L2 ");
        assertEquals(2, byClassName.size());
        verify(groupRepository).searchByClassName("L2");
    }

    @Test
    void findByIdReturnsGroupOrThrowsNotFound() {
        Group existing = group(1L, "L2-INFO-A", 30, schoolClass(1L, "L2 Informatique", "L2"));
        when(groupRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(groupRepository.findById(404L)).thenReturn(Optional.empty());

        assertEquals("L2-INFO-A", groupService.findById(1L).name());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> groupService.findById(404L));
        assertEquals("Group not found with id 404", ex.getMessage());
    }
}
