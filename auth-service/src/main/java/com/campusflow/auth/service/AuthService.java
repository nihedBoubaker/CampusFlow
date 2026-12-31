package com.campusflow.auth.service;

import com.campusflow.auth.dto.AuthResponse;
import com.campusflow.auth.dto.LoginRequest;
import com.campusflow.auth.dto.RegisterRequest;
import com.campusflow.auth.dto.TokenValidationResponse;
import com.campusflow.auth.dto.UserCreateRequest;
import com.campusflow.auth.dto.UserResponse;
import com.campusflow.auth.dto.UserUpdateRequest;
import com.campusflow.auth.entity.Role;
import com.campusflow.auth.entity.User;
import com.campusflow.auth.mapper.UserMapper;
import com.campusflow.auth.repository.UserRepository;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.exception.UnauthorizedException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.common.security.SecurityUtils;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    // Inscription publique : seuls STUDENT et PROFESSOR sont autorisés (ADMIN refusé en 403).
    public UserResponse register(RegisterRequest request) {
        Role role = request.role() == null ? Role.STUDENT : request.role();
        if (role == Role.ADMIN) {
            throw new ForbiddenException("Public registration cannot create ADMIN accounts");
        }
        return createAccount(request.email(), request.password(), request.firstName(), request.lastName(),
                role, request.studentId(), request.professorId());
    }

    @Transactional
    public UserResponse createUser(UserCreateRequest request) {
        return createAccount(request.email(), request.password(), request.firstName(), request.lastName(),
                request.role(), request.studentId(), request.professorId());
    }

    @Transactional(readOnly = true)
    // Vérifie l'email, le mot de passe BCrypt puis l'état du compte avant d'émettre le JWT.
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new UnauthorizedException("Invalid email or password");
        }
        if (!user.isEnabled()) {
            throw new ForbiddenException("This account is disabled");
        }
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole().name(),
                user.getStudentId(), user.getProfessorId());
        // Le jeton porte l'identité (uid, rôle, sid/pid) et expire après expiration-ms (24 h par défaut).
        String token = jwtService.generateToken(principal);
        return new AuthResponse(token, "Bearer", jwtService.getExpirationMs(), user.getId(), user.getEmail(),
                user.getRole(), user.getFirstName(), user.getLastName(), user.getStudentId(), user.getProfessorId());
    }

    // Vérifie un jeton à la demande sans lever d'erreur : la réponse indique simplement s'il est valide.
    public TokenValidationResponse validateToken(String token) {
        try {
            AuthenticatedUser user = jwtService.parseToken(token);
            return new TokenValidationResponse(true, user.userId(), user.email(), user.role(), user.studentId(), user.professorId());
        } catch (JwtException | IllegalArgumentException ex) {
            return new TokenValidationResponse(false, null, null, null, null, null);
        }
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser() {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.userId())
                .orElseThrow(() -> new UnauthorizedException("Authenticated user no longer exists"));
        return UserMapper.toResponse(user);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllUsers() {
        return UserMapper.toResponseList(userRepository.findAll());
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (!current.isAdmin() && !current.userId().equals(id)) {
            throw new ForbiddenException("You can only consult your own account");
        }
        return UserMapper.toResponse(findUser(id));
    }

    @Transactional
    // Un utilisateur ne modifie que son compte ; seul un ADMIN peut modifier celui d'un autre ou changer le statut enabled.
    public UserResponse updateUser(Long id, UserUpdateRequest request) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (!current.isAdmin() && !current.userId().equals(id)) {
            throw new ForbiddenException("You can only modify your own account");
        }
        if (request.enabled() != null && !current.isAdmin()) {
            throw new ForbiddenException("Only an administrator can change the enabled status of an account");
        }
        User user = findUser(id);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        if (request.password() != null && !request.password().isBlank()) {
            user.setPassword(passwordEncoder.encode(request.password()));
        }
        if (request.enabled() != null) {
            user.setEnabled(request.enabled());
        }
        return UserMapper.toResponse(userRepository.save(user));
    }

    @Transactional
    public void deleteUser(Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.userId().equals(id)) {
            throw new BadRequestException("You cannot delete your own account");
        }
        userRepository.delete(findUser(id));
    }

    // Création commune (inscription publique et création ADMIN) : email normalisé, unicité, cohérence rôle/profil, mot de passe haché.
    private UserResponse createAccount(String rawEmail, String rawPassword, String firstName, String lastName,
                                       Role role, Long studentId, Long professorId) {
        String email = normalizeEmail(rawEmail);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A user with email '" + email + "' already exists");
        }
        validateRoleLinkage(role, studentId, professorId);
        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .firstName(firstName.trim())
                .lastName(lastName.trim())
                .role(role)
                .studentId(studentId)
                .professorId(professorId)
                .enabled(true)
                .build();
        return UserMapper.toResponse(userRepository.save(user));
    }

    // Cohérence rôle/profil : STUDENT exige studentId, PROFESSOR exige professorId, ADMIN n'en accepte aucun.
    private void validateRoleLinkage(Role role, Long studentId, Long professorId) {
        switch (role) {
            case STUDENT -> {
                if (studentId == null) {
                    throw new BadRequestException("studentId is required for STUDENT accounts");
                }
                if (professorId != null) {
                    throw new BadRequestException("professorId must not be set for STUDENT accounts");
                }
            }
            case PROFESSOR -> {
                if (professorId == null) {
                    throw new BadRequestException("professorId is required for PROFESSOR accounts");
                }
                if (studentId != null) {
                    throw new BadRequestException("studentId must not be set for PROFESSOR accounts");
                }
            }
            case ADMIN -> {
                if (studentId != null || professorId != null) {
                    throw new BadRequestException("ADMIN accounts must not be linked to a student or professor");
                }
            }
        }
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id " + id));
    }

    private String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }
}
