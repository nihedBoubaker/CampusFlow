package com.campusflow.academic.config;

import com.campusflow.academic.entity.CourseSession;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.entity.Subject;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.DepartmentRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SchoolClassRepository;
import com.campusflow.academic.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class AcademicDataSeeder implements CommandLineRunner {

    private final DepartmentRepository departmentRepository;
    private final SchoolClassRepository schoolClassRepository;
    private final GroupRepository groupRepository;
    private final SubjectRepository subjectRepository;
    private final CourseSessionRepository courseSessionRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (departmentRepository.count() > 0) {
            log.info("Academic seed skipped: {} department(s) already exist", departmentRepository.count());
            return;
        }

        Department informatique = departmentRepository.save(Department.builder()
                .code("INFO")
                .name("Informatique")
                .description("Departement d'informatique et de genie logiciel")
                .build());

        SchoolClass l2 = schoolClassRepository.save(SchoolClass.builder()
                .name("L2 Informatique").level("L2").department(informatique).build());
        SchoolClass l3 = schoolClassRepository.save(SchoolClass.builder()
                .name("L3 Informatique").level("L3").department(informatique).build());

        Group group1 = groupRepository.save(Group.builder()
                .name("L2-INFO-A").capacity(30).schoolClass(l2).build());
        Group group2 = groupRepository.save(Group.builder()
                .name("L2-INFO-B").capacity(30).schoolClass(l2).build());
        Group group3 = groupRepository.save(Group.builder()
                .name("L3-INFO-A").capacity(25).schoolClass(l3).build());

        Subject spring = subjectRepository.save(Subject.builder()
                .code("SPRING")
                .name("Java EE & Spring Boot")
                .description("Architecture microservices, Spring Boot, Spring Cloud et securite JWT")
                .credits(6)
                .department(informatique)
                .professorIds(new LinkedHashSet<>(List.of(1L)))
                .build());
        Subject databases = subjectRepository.save(Subject.builder()
                .code("DBA")
                .name("Bases de donnees avancees")
                .description("Modelisation, optimisation SQL et transactions")
                .credits(5)
                .department(informatique)
                .professorIds(new LinkedHashSet<>(List.of(2L)))
                .build());
        Subject networks = subjectRepository.save(Subject.builder()
                .code("RES")
                .name("Reseaux et Securite")
                .description("Protocoles reseau, securite des systemes et cryptographie appliquee")
                .credits(4)
                .department(informatique)
                .professorIds(new LinkedHashSet<>(List.of(1L)))
                .build());

        courseSessionRepository.save(CourseSession.builder()
                .title("Seance 1 - Spring Boot Fundamentals")
                .subject(spring).group(group1).professorId(1L).room("A101")
                .date(LocalDate.of(2026, 12, 14)).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(10, 0))
                .build());
        courseSessionRepository.save(CourseSession.builder()
                .title("Seance 2 - Spring Data JPA")
                .subject(spring).group(group1).professorId(1L).room("A101")
                .date(LocalDate.of(2026, 12, 16)).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(10, 0))
                .build());
        courseSessionRepository.save(CourseSession.builder()
                .title("Seance 1 - Bases de donnees avancees")
                .subject(databases).group(group2).professorId(2L).room("B202")
                .date(LocalDate.of(2026, 12, 15)).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(12, 0))
                .build());
        courseSessionRepository.save(CourseSession.builder()
                .title("Seance 1 - Reseaux et Securite")
                .subject(networks).group(group1).professorId(1L).room("C303")
                .date(LocalDate.of(2026, 12, 18)).startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(16, 0))
                .build());

        log.info("Academic seed completed: 1 department, 2 classes (L3 id={}), 3 groups id={},{},{}, 3 subjects, 4 sessions (2026-12-14 to 2026-12-18)",
                l3.getId(), group1.getId(), group2.getId(), group3.getId());
    }
}
