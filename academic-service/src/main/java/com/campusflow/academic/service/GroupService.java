package com.campusflow.academic.service;

import com.campusflow.academic.client.RemoteStudentResponse;
import com.campusflow.academic.client.StudentClient;
import com.campusflow.academic.dto.GroupRequest;
import com.campusflow.academic.dto.GroupResponse;
import com.campusflow.academic.dto.GroupStudentsResponse;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.mapper.AcademicMapper;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SchoolClassRepository;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupService {

    private final GroupRepository groupRepository;
    private final SchoolClassRepository schoolClassRepository;
    private final CourseSessionRepository courseSessionRepository;
    private final StudentClient studentClient;

    @Transactional
    public GroupResponse create(GroupRequest request) {
        SchoolClass schoolClass = getClass(request.classId());
        String name = request.name().trim();
        if (groupRepository.existsByNameIgnoreCaseAndSchoolClassId(name, request.classId())) {
            throw new ConflictException("A group named '" + name + "' already exists in this class");
        }
        Group group = Group.builder()
                .name(name)
                .capacity(request.capacity())
                .schoolClass(schoolClass)
                .build();
        return AcademicMapper.toResponse(groupRepository.save(group));
    }

    @Transactional(readOnly = true)
    public List<GroupResponse> findAll(Long classId, String className) {
        List<Group> groups;
        if (className != null && !className.isBlank()) {
            groups = groupRepository.searchByClassName(className.trim());
        } else if (classId != null) {
            groups = groupRepository.findBySchoolClassIdOrderByNameAsc(classId);
        } else {
            groups = groupRepository.findAll().stream()
                    .sorted(Comparator.comparing(Group::getName))
                    .toList();
        }
        return groups.stream().map(AcademicMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public GroupResponse findById(Long id) {
        return AcademicMapper.toResponse(getGroup(id));
    }

    @Transactional
    public GroupResponse update(Long id, GroupRequest request) {
        Group group = getGroup(id);
        SchoolClass schoolClass = getClass(request.classId());
        String name = request.name().trim();
        boolean sameClass = group.getSchoolClass().getId().equals(request.classId());
        if ((!sameClass || !group.getName().equalsIgnoreCase(name))
                && groupRepository.existsByNameIgnoreCaseAndSchoolClassId(name, request.classId())) {
            throw new ConflictException("A group named '" + name + "' already exists in this class");
        }
        group.setName(name);
        group.setCapacity(request.capacity());
        group.setSchoolClass(schoolClass);
        return AcademicMapper.toResponse(groupRepository.save(group));
    }

    @Transactional
    // Refuse la suppression si des séances sont planifiées ou si student-service signale des étudiants affectés.
    public void delete(Long id) {
        Group group = getGroup(id);
        if (courseSessionRepository.existsByGroupId(id)) {
            throw new ConflictException("Group cannot be deleted because course sessions are scheduled for it");
        }
        List<RemoteStudentResponse> students = studentClient.getStudentsByGroup(id);
        if (students != null && !students.isEmpty()) {
            throw new ConflictException("Group cannot be deleted because " + students.size() + " student(s) are assigned to it");
        }
        groupRepository.delete(group);
    }

    @Transactional(readOnly = true)
    // Enrichit le groupe avec ses étudiants obtenus par OpenFeign auprès de student-service.
    public GroupStudentsResponse getStudents(Long groupId) {
        Group group = getGroup(groupId);
        List<RemoteStudentResponse> students = studentClient.getStudentsByGroup(groupId);
        return new GroupStudentsResponse(group.getId(), group.getName(), group.getSchoolClass().getName(),
                students.size(), students);
    }

    private Group getGroup(Long id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found with id " + id));
    }

    private SchoolClass getClass(Long id) {
        return schoolClassRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found with id " + id));
    }
}
