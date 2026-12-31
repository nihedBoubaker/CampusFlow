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
import com.campusflow.auth.repository.UserRepository;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.exception.UnauthorizedException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.common.security.SecurityUtils;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @InjectMocks
    private AuthService authService;

    private User user(Long id, String email, Role role, Long studentId, Long professorId, boolean enabled) {
        return User.builder()
                .id(id)
                .email(email)
                .password("encoded-password")
                .firstName("First")
                .lastName("Last")
                .role(role)
                .studentId(studentId)
                .professorId(professorId)
                .enabled(enabled)
                .build();
    }

    private void stubSaveAssignsId(Long id) {
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(id);
            return saved;
        });
    }

    @Test
    void registerDefaultsToStudentAndNormalizesFields() {
        when(userRepository.existsByEmailIgnoreCase("new.student@campusflow.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret@123")).thenReturn("encoded-secret");
        stubSaveAssignsId(20L);

        RegisterRequest request = new RegisterRequest(" New.Student@CampusFlow.com ", "Secret@123", " New ", " Student ", null, 7L, null);
        UserResponse response = authService.register(request);

        assertEquals(20L, response.id());
        assertEquals("new.student@campusflow.com", response.email());
        assertEquals("New", response.firstName());
        assertEquals("Student", response.lastName());
        assertEquals(Role.STUDENT, response.role());
        assertEquals(7L, response.studentId());
        assertNull(response.professorId());
        assertTrue(response.enabled());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals("encoded-secret", captor.getValue().getPassword());
    }

    @Test
    void registerStudentRequiresStudentId() {
        when(userRepository.existsByEmailIgnoreCase("student@campusflow.com")).thenReturn(false);
        RegisterRequest request = new RegisterRequest("student@campusflow.com", "Secret@123", "A", "B", Role.STUDENT, null, null);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> authService.register(request));
        assertEquals("studentId is required for STUDENT accounts", ex.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerStudentRejectsProfessorLinkage() {
        when(userRepository.existsByEmailIgnoreCase("student@campusflow.com")).thenReturn(false);
        RegisterRequest request = new RegisterRequest("student@campusflow.com", "Secret@123", "A", "B", Role.STUDENT, 1L, 1L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> authService.register(request));
        assertEquals("professorId must not be set for STUDENT accounts", ex.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerProfessorRequiresProfessorIdAndRejectsStudentLinkage() {
        when(userRepository.existsByEmailIgnoreCase("prof@campusflow.com")).thenReturn(false);
        RegisterRequest missingProfessorId = new RegisterRequest("prof@campusflow.com", "Secret@123", "A", "B", Role.PROFESSOR, null, null);
        BadRequestException ex = assertThrows(BadRequestException.class, () -> authService.register(missingProfessorId));
        assertEquals("professorId is required for PROFESSOR accounts", ex.getMessage());

        RegisterRequest withStudentId = new RegisterRequest("prof@campusflow.com", "Secret@123", "A", "B", Role.PROFESSOR, 1L, 2L);
        BadRequestException ex2 = assertThrows(BadRequestException.class, () -> authService.register(withStudentId));
        assertEquals("studentId must not be set for PROFESSOR accounts", ex2.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerProfessorWithValidLinkageSucceeds() {
        when(userRepository.existsByEmailIgnoreCase("prof@campusflow.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret@123")).thenReturn("encoded-secret");
        stubSaveAssignsId(21L);

        RegisterRequest request = new RegisterRequest("prof@campusflow.com", "Secret@123", "Pro", "Fessor", Role.PROFESSOR, null, 5L);
        UserResponse response = authService.register(request);

        assertEquals(Role.PROFESSOR, response.role());
        assertEquals(5L, response.professorId());
        assertNull(response.studentId());
    }

    @Test
    void registerAdminIsForbidden() {
        RegisterRequest request = new RegisterRequest("admin2@campusflow.com", "Secret@123", "A", "B", Role.ADMIN, null, null);
        ForbiddenException ex = assertThrows(ForbiddenException.class, () -> authService.register(request));
        assertEquals("Public registration cannot create ADMIN accounts", ex.getMessage());
        verifyNoInteractions(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void registerDuplicateEmailThrowsConflict() {
        when(userRepository.existsByEmailIgnoreCase("alice.dupont@campusflow.com")).thenReturn(true);
        RegisterRequest request = new RegisterRequest("ALICE.DUPONT@campusflow.com", "Secret@123", "A", "B", Role.STUDENT, 1L, null);

        ConflictException ex = assertThrows(ConflictException.class, () -> authService.register(request));
        assertTrue(ex.getMessage().contains("already exists"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void createUserAllowsAdminRoleWithoutLinkage() {
        when(userRepository.existsByEmailIgnoreCase("admin2@campusflow.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret@123")).thenReturn("encoded-secret");
        stubSaveAssignsId(30L);

        UserCreateRequest request = new UserCreateRequest("admin2@campusflow.com", "Secret@123", "Second", "Admin", Role.ADMIN, null, null);
        UserResponse response = authService.createUser(request);

        assertEquals(Role.ADMIN, response.role());
        assertEquals(30L, response.id());
        assertTrue(response.enabled());
    }

    @Test
    void createUserRejectsAdminWithLinkage() {
        when(userRepository.existsByEmailIgnoreCase("admin2@campusflow.com")).thenReturn(false);
        UserCreateRequest request = new UserCreateRequest("admin2@campusflow.com", "Secret@123", "Second", "Admin", Role.ADMIN, 1L, null);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> authService.createUser(request));
        assertEquals("ADMIN accounts must not be linked to a student or professor", ex.getMessage());
    }

    @Test
    void loginReturnsTokenAndProfileForValidCredentials() {
        User alice = user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true);
        when(userRepository.findByEmailIgnoreCase("alice.dupont@campusflow.com")).thenReturn(Optional.of(alice));
        when(passwordEncoder.matches("Student@123", "encoded-password")).thenReturn(true);
        when(jwtService.generateToken(any(AuthenticatedUser.class))).thenReturn("signed-jwt");
        when(jwtService.getExpirationMs()).thenReturn(86_400_000L);

        AuthResponse response = authService.login(new LoginRequest(" ALICE.DUPONT@campusflow.com ", "Student@123"));

        assertEquals("signed-jwt", response.token());
        assertEquals("Bearer", response.tokenType());
        assertEquals(86_400_000L, response.expiresIn());
        assertEquals(4L, response.userId());
        assertEquals("alice.dupont@campusflow.com", response.email());
        assertEquals(Role.STUDENT, response.role());
        assertEquals("First", response.firstName());
        assertEquals("Last", response.lastName());
        assertEquals(1L, response.studentId());
        assertNull(response.professorId());

        ArgumentCaptor<AuthenticatedUser> captor = ArgumentCaptor.forClass(AuthenticatedUser.class);
        verify(jwtService).generateToken(captor.capture());
        assertEquals(4L, captor.getValue().userId());
        assertEquals(1L, captor.getValue().studentId());
        assertNull(captor.getValue().professorId());
        assertEquals("STUDENT", captor.getValue().role());
    }

    @Test
    void loginUnknownEmailThrowsUnauthorized() {
        when(userRepository.findByEmailIgnoreCase("ghost@campusflow.com")).thenReturn(Optional.empty());
        UnauthorizedException ex = assertThrows(UnauthorizedException.class,
                () -> authService.login(new LoginRequest("ghost@campusflow.com", "Secret@123")));
        assertEquals("Invalid email or password", ex.getMessage());
        verifyNoInteractions(passwordEncoder);
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void loginWrongPasswordThrowsUnauthorized() {
        User alice = user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true);
        when(userRepository.findByEmailIgnoreCase("alice.dupont@campusflow.com")).thenReturn(Optional.of(alice));
        when(passwordEncoder.matches("wrong", "encoded-password")).thenReturn(false);

        UnauthorizedException ex = assertThrows(UnauthorizedException.class,
                () -> authService.login(new LoginRequest("alice.dupont@campusflow.com", "wrong")));
        assertEquals("Invalid email or password", ex.getMessage());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void loginDisabledAccountThrowsForbidden() {
        User disabled = user(9L, "disabled@campusflow.com", Role.PROFESSOR, null, 9L, false);
        when(userRepository.findByEmailIgnoreCase("disabled@campusflow.com")).thenReturn(Optional.of(disabled));
        when(passwordEncoder.matches("Secret@123", "encoded-password")).thenReturn(true);

        ForbiddenException ex = assertThrows(ForbiddenException.class,
                () -> authService.login(new LoginRequest("disabled@campusflow.com", "Secret@123")));
        assertEquals("This account is disabled", ex.getMessage());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void validateTokenReturnsClaimsForValidToken() {
        when(jwtService.parseToken("valid-token")).thenReturn(
                new AuthenticatedUser(2L, "sophie.martin@campusflow.com", "PROFESSOR", null, 1L));

        TokenValidationResponse response = authService.validateToken("valid-token");

        assertTrue(response.valid());
        assertEquals(2L, response.userId());
        assertEquals("sophie.martin@campusflow.com", response.email());
        assertEquals("PROFESSOR", response.role());
        assertNull(response.studentId());
        assertEquals(1L, response.professorId());
    }

    @Test
    void validateTokenReturnsInvalidForMalformedOrIllegalTokens() {
        when(jwtService.parseToken("bad-token")).thenThrow(new MalformedJwtException("bad"));
        when(jwtService.parseToken("")).thenThrow(new IllegalArgumentException("empty"));

        TokenValidationResponse malformed = authService.validateToken("bad-token");
        assertFalse(malformed.valid());
        assertNull(malformed.userId());
        assertNull(malformed.email());
        assertNull(malformed.role());

        TokenValidationResponse empty = authService.validateToken("");
        assertFalse(empty.valid());
    }

    @Test
    void getCurrentUserReturnsProfileOfAuthenticatedUser() {
        User alice = user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true);
        when(userRepository.findById(4L)).thenReturn(Optional.of(alice));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null));

            UserResponse response = authService.getCurrentUser();

            assertEquals(4L, response.id());
            assertEquals("alice.dupont@campusflow.com", response.email());
            assertEquals(Role.STUDENT, response.role());
            assertEquals(1L, response.studentId());
        }
    }

    @Test
    void getCurrentUserThrowsUnauthorizedWhenAccountWasDeleted() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(99L, "ghost@campusflow.com", "STUDENT", 9L, null));

            UnauthorizedException ex = assertThrows(UnauthorizedException.class, () -> authService.getCurrentUser());
            assertEquals("Authenticated user no longer exists", ex.getMessage());
        }
    }

    @Test
    void getAllUsersMapsAllAccounts() {
        when(userRepository.findAll()).thenReturn(List.of(
                user(1L, "admin@campusflow.com", Role.ADMIN, null, null, true),
                user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true)));

        List<UserResponse> users = authService.getAllUsers();

        assertEquals(2, users.size());
        assertEquals("admin@campusflow.com", users.get(0).email());
        assertEquals(Role.STUDENT, users.get(1).role());
    }

    @Test
    void getUserByIdAllowsOwnerAndAdminButForbidsOthers() {
        User alice = user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true);
        when(userRepository.findById(4L)).thenReturn(Optional.of(alice));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(5L, "yassine.benali@campusflow.com", "STUDENT", 2L, null));

            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> authService.getUserById(4L));
            assertEquals("You can only consult your own account", ex.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null));
            assertEquals("alice.dupont@campusflow.com", authService.getUserById(4L).email());

            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
            assertEquals(4L, authService.getUserById(4L).id());
        }
    }

    @Test
    void getUserByIdThrowsNotFoundForUnknownUser() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

            ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> authService.getUserById(999L));
            assertEquals("User not found with id 999", ex.getMessage());
        }
    }

    @Test
    void nonAdminCannotChangeEnabledFlagOrModifyAnotherAccount() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null));

            UserUpdateRequest disableSelf = new UserUpdateRequest("Alice", "Dupont", null, false);
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> authService.updateUser(4L, disableSelf));
            assertEquals("Only an administrator can change the enabled status of an account", ex.getMessage());

            UserUpdateRequest otherUser = new UserUpdateRequest("Other", "User", null, null);
            ForbiddenException ex2 = assertThrows(ForbiddenException.class, () -> authService.updateUser(5L, otherUser));
            assertEquals("You can only modify your own account", ex2.getMessage());
        }
        verify(userRepository, never()).save(any());
    }

    @Test
    void userCanUpdateOwnNamesAndPassword() {
        User alice = user(4L, "alice.dupont@campusflow.com", Role.STUDENT, 1L, null, true);
        when(userRepository.findById(4L)).thenReturn(Optional.of(alice));
        when(passwordEncoder.encode("NewPass@123")).thenReturn("new-encoded");
        when(userRepository.save(alice)).thenReturn(alice);

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null));

            UserResponse response = authService.updateUser(4L, new UserUpdateRequest(" Alice ", " Dupont ", "NewPass@123", null));

            assertEquals("Alice", response.firstName());
            assertEquals("Dupont", response.lastName());
            assertTrue(response.enabled());
            assertEquals("new-encoded", alice.getPassword());
            verify(passwordEncoder).encode("NewPass@123");
        }
    }

    @Test
    void adminCanDisableAnotherAccount() {
        User bob = user(5L, "yassine.benali@campusflow.com", Role.STUDENT, 2L, null, true);
        when(userRepository.findById(5L)).thenReturn(Optional.of(bob));
        when(userRepository.save(bob)).thenReturn(bob);

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

            UserResponse response = authService.updateUser(5L, new UserUpdateRequest("Yassine", "Benali", null, false));

            assertFalse(response.enabled());
            assertFalse(bob.isEnabled());
            verify(passwordEncoder, never()).encode(anyString());
        }
    }

    @Test
    void deleteUserRejectsSelfDeletion() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

            BadRequestException ex = assertThrows(BadRequestException.class, () -> authService.deleteUser(1L));
            assertEquals("You cannot delete your own account", ex.getMessage());
        }
        verify(userRepository, never()).delete(any());
    }

    @Test
    void deleteUserRemovesExistingAccountAndRejectsUnknown() {
        User bob = user(5L, "yassine.benali@campusflow.com", Role.STUDENT, 2L, null, true);
        when(userRepository.findById(5L)).thenReturn(Optional.of(bob));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(
                    new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

            ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> authService.deleteUser(999L));
            assertEquals("User not found with id 999", ex.getMessage());

            authService.deleteUser(5L);
            verify(userRepository).delete(bob);
        }
    }
}
