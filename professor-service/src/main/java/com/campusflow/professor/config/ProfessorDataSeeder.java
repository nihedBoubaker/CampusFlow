package com.campusflow.professor.config;

import com.campusflow.professor.entity.Professor;
import com.campusflow.professor.repository.ProfessorRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ProfessorDataSeeder implements CommandLineRunner {

    private final ProfessorRepository professorRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (professorRepository.count() > 0) {
            log.info("Professor seed skipped: {} professor(s) already exist", professorRepository.count());
            return;
        }
        seed("MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", "+33611111111", 1L, List.of(1L, 3L));
        seed("BEN001", "Karim", "Benali", "karim.benali@campusflow.com", "+33622222222", 1L, List.of(2L));
        log.info("Professor seed completed: {} professors created (ids 1-2)", professorRepository.count());
    }

    private void seed(String number, String firstName, String lastName, String email, String phone, Long departmentId, List<Long> subjectIds) {
        Professor professor = Professor.builder()
                .employeeNumber(number)
                .firstName(firstName)
                .lastName(lastName)
                .email(email)
                .phone(phone)
                .departmentId(departmentId)
                .subjectIds(new LinkedHashSet<>(subjectIds))
                .build();
        professorRepository.save(professor);
    }
}
