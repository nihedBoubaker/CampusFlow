package com.campusflow.student.config;

import com.campusflow.student.entity.Student;
import com.campusflow.student.repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
@Slf4j
public class StudentDataSeeder implements CommandLineRunner {

    private final StudentRepository studentRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (studentRepository.count() > 0) {
            log.info("Student seed skipped: {} student(s) already exist", studentRepository.count());
            return;
        }
        seed("ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", "+33601020304", LocalDate.of(2004, 3, 12), 1L);
        seed("ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", "+33602030405", LocalDate.of(2003, 11, 5), 1L);
        seed("ETU003", "Chloe", "Martin", "chloe.martin@campusflow.com", "+33603040506", LocalDate.of(2004, 7, 21), 1L);
        seed("ETU004", "Omar", "Haddad", "omar.haddad@campusflow.com", "+33604050607", LocalDate.of(2003, 2, 14), 2L);
        seed("ETU005", "Lea", "Bernard", "lea.bernard@campusflow.com", "+33605060708", LocalDate.of(2004, 9, 30), 2L);
        seed("ETU006", "Thomas", "Petit", "thomas.petit@campusflow.com", "+33606070809", LocalDate.of(2002, 12, 8), 3L);
        log.info("Student seed completed: {} students created (ids 1-6, groups 1-3)", studentRepository.count());
    }

    private void seed(String number, String firstName, String lastName, String email, String phone, LocalDate birthDate, Long groupId) {
        Student student = Student.builder()
                .studentNumber(number)
                .firstName(firstName)
                .lastName(lastName)
                .email(email)
                .phone(phone)
                .dateOfBirth(birthDate)
                .groupId(groupId)
                .build();
        studentRepository.save(student);
    }
}
