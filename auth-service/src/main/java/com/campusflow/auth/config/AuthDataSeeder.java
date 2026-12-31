package com.campusflow.auth.config;

import com.campusflow.auth.entity.Role;
import com.campusflow.auth.entity.User;
import com.campusflow.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuthDataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            log.info("Auth seed skipped: {} account(s) already exist", userRepository.count());
            return;
        }
        seed("admin@campusflow.com", "Admin@123", "Admin", "CampusFlow", Role.ADMIN, null, null);
        seed("sophie.martin@campusflow.com", "Prof@123", "Sophie", "Martin", Role.PROFESSOR, null, 1L);
        seed("karim.benali@campusflow.com", "Prof@123", "Karim", "Benali", Role.PROFESSOR, null, 2L);
        seed("alice.dupont@campusflow.com", "Student@123", "Alice", "Dupont", Role.STUDENT, 1L, null);
        seed("yassine.benali@campusflow.com", "Student@123", "Yassine", "Benali", Role.STUDENT, 2L, null);
        seed("chloe.martin@campusflow.com", "Student@123", "Chloe", "Martin", Role.STUDENT, 3L, null);
        seed("omar.haddad@campusflow.com", "Student@123", "Omar", "Haddad", Role.STUDENT, 4L, null);
        seed("lea.bernard@campusflow.com", "Student@123", "Lea", "Bernard", Role.STUDENT, 5L, null);
        seed("thomas.petit@campusflow.com", "Student@123", "Thomas", "Petit", Role.STUDENT, 6L, null);
        log.info("Auth seed completed: {} accounts created", userRepository.count());
    }

    private void seed(String email, String rawPassword, String firstName, String lastName, Role role, Long studentId, Long professorId) {
        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .firstName(firstName)
                .lastName(lastName)
                .role(role)
                .studentId(studentId)
                .professorId(professorId)
                .enabled(true)
                .build();
        userRepository.save(user);
    }
}
