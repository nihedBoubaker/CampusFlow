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
import com.campusflow.student.mapper.StudentMapper;
import com.campusflow.student.repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class StudentService {

    private final StudentRepository studentRepository;
    private final AcademicClient academicClient;

    @Transactional
    // Unicité de l'email et du numéro étudiant, puis vérification du groupe via OpenFeign (academic-service).
    public StudentResponse create(StudentRequest request) {
        String email = normalizeEmail(request.email());
        String studentNumber = request.studentNumber().trim().toUpperCase(Locale.ROOT);
        if (studentRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A student with email '" + email + "' already exists");
        }
        if (studentRepository.existsByStudentNumberIgnoreCase(studentNumber)) {
            throw new ConflictException("A student with number '" + studentNumber + "' already exists");
        }
        if (request.groupId() != null) {
            verifyGroupExists(request.groupId());
        }
        Student student = Student.builder()
                .studentNumber(studentNumber)
                .firstName(request.firstName().trim())
                .lastName(request.lastName().trim())
                .email(email)
                .phone(blankToNull(request.phone()))
                .dateOfBirth(request.dateOfBirth())
                .groupId(request.groupId())
                .build();
        return StudentMapper.toResponse(studentRepository.save(student));
    }

    @Transactional(readOnly = true)
    public List<StudentResponse> findAll() {
        return StudentMapper.toResponseList(studentRepository.findAll());
    }

    @Transactional(readOnly = true)
    // Contrôle de propriété : un étudiant ne consulte que sa propre fiche (rôle et studentId issus du JWT).
    public StudentResponse findById(Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent() && (current.studentId() == null || !current.studentId().equals(id))) {
            throw new ForbiddenException("A student can only consult their own information");
        }
        return StudentMapper.toResponse(getStudent(id));
    }

    @Transactional(readOnly = true)
    // Si className est fourni, academic-service renvoie les groupes de la classe ; le filtrage par nom est fait en mémoire.
    public List<StudentResponse> search(String name, Long groupId, String className) {
        String normalizedName = (name == null || name.isBlank()) ? null : name.trim();
        List<Student> students;
        if (className != null && !className.isBlank()) {
            List<Long> groupIds = academicClient.searchGroups(className.trim()).stream()
                    .map(RemoteGroupResponse::id)
                    .toList();
            if (groupId != null) {
                groupIds = groupIds.contains(groupId) ? List.of(groupId) : List.of();
            }
            if (groupIds.isEmpty()) {
                return List.of();
            }
            students = studentRepository.findByGroupIdInOrderByLastNameAscFirstNameAsc(groupIds).stream()
                    .filter(student -> matchesName(student, normalizedName))
                    .toList();
        } else {
            students = studentRepository.search(normalizedName, groupId);
        }
        return StudentMapper.toResponseList(students);
    }

    @Transactional
    public StudentResponse update(Long id, StudentRequest request) {
        Student student = getStudent(id);
        String email = normalizeEmail(request.email());
        String studentNumber = request.studentNumber().trim().toUpperCase(Locale.ROOT);
        if (!student.getEmail().equalsIgnoreCase(email) && studentRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A student with email '" + email + "' already exists");
        }
        if (!student.getStudentNumber().equalsIgnoreCase(studentNumber) && studentRepository.existsByStudentNumberIgnoreCase(studentNumber)) {
            throw new ConflictException("A student with number '" + studentNumber + "' already exists");
        }
        if (request.groupId() != null && !request.groupId().equals(student.getGroupId())) {
            verifyGroupExists(request.groupId());
        }
        student.setStudentNumber(studentNumber);
        student.setFirstName(request.firstName().trim());
        student.setLastName(request.lastName().trim());
        student.setEmail(email);
        student.setPhone(blankToNull(request.phone()));
        student.setDateOfBirth(request.dateOfBirth());
        student.setGroupId(request.groupId());
        return StudentMapper.toResponse(studentRepository.save(student));
    }

    @Transactional
    // Affectation d'un étudiant à un groupe existant, vérifié par appel Feign à academic-service.
    public StudentResponse assignGroup(Long id, AssignGroupRequest request) {
        Student student = getStudent(id);
        verifyGroupExists(request.groupId());
        student.setGroupId(request.groupId());
        return StudentMapper.toResponse(studentRepository.save(student));
    }

    @Transactional
    public void delete(Long id) {
        Student student = getStudent(id);
        studentRepository.delete(student);
    }

    @Transactional(readOnly = true)
    public List<StudentResponse> findByGroup(Long groupId) {
        return StudentMapper.toResponseList(studentRepository.findByGroupIdOrderByLastNameAscFirstNameAsc(groupId));
    }

    private Student getStudent(Long id) {
        return studentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found with id " + id));
    }

    // Appel OpenFeign à academic-service : le jeton est propagé par FeignRequestInterceptor, un groupe absent lève 400.
    private void verifyGroupExists(Long groupId) {
        RemoteGroupResponse group = academicClient.getGroup(groupId);
        if (group == null || group.id() == null) {
            throw new BadRequestException("Group does not exist with id " + groupId);
        }
    }

    private boolean matchesName(Student student, String name) {
        if (name == null) {
            return true;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return student.getFirstName().toLowerCase(Locale.ROOT).contains(lower)
                || student.getLastName().toLowerCase(Locale.ROOT).contains(lower)
                || (student.getFirstName() + " " + student.getLastName()).toLowerCase(Locale.ROOT).contains(lower);
    }

    private String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
