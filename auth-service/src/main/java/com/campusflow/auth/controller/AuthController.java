package com.campusflow.auth.controller;

import com.campusflow.auth.dto.AuthResponse;
import com.campusflow.auth.dto.LoginRequest;
import com.campusflow.auth.dto.RegisterRequest;
import com.campusflow.auth.dto.TokenValidationResponse;
import com.campusflow.auth.dto.UserCreateRequest;
import com.campusflow.auth.dto.UserResponse;
import com.campusflow.auth.dto.UserUpdateRequest;
import com.campusflow.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication & Users", description = "Registration, login, JWT validation and account management")
// Couche REST de l'authentification : inscription, connexion, validation de jeton et gestion des comptes.
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "Register a new account", description = "Public registration. Allowed roles: STUDENT (requires studentId) or PROFESSOR (requires professorId). ADMIN accounts are created by an administrator via POST /api/auth/users.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account created"),
            @ApiResponse(responseCode = "400", description = "Validation error or invalid role linkage"),
            @ApiResponse(responseCode = "403", description = "Public registration of an ADMIN account is forbidden"),
            @ApiResponse(responseCode = "409", description = "Email already used")
    })
    // Endpoint public : crée un compte STUDENT ou PROFESSOR (jamais ADMIN).
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Authenticate with email and password", description = "Returns a signed JWT token usable in the Authorize button of every microservice Swagger UI.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authentication successful"),
            @ApiResponse(responseCode = "401", description = "Invalid email or password"),
            @ApiResponse(responseCode = "403", description = "Account disabled")
    })
    // Endpoint public : authentifie l'utilisateur et renvoie le JWT à utiliser dans Swagger ou les appels REST.
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/validate")
    @SecurityRequirements
    @Operation(summary = "Validate a JWT token")
    public TokenValidationResponse validateToken(
            @Parameter(description = "JWT token to validate", required = true) @RequestParam String token) {
        return authService.validateToken(token);
    }

    @GetMapping("/me")
    @Operation(summary = "Get the authenticated user profile")
    public UserResponse me() {
        return authService.getCurrentUser();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account (ADMIN)", description = "Creates an account with any role: ADMIN, PROFESSOR (requires professorId) or STUDENT (requires studentId).")
    // Création réservée au rôle ADMIN (règle SecurityConfig) pour n'importe quel rôle.
    public UserResponse createUser(@Valid @RequestBody UserCreateRequest request) {
        return authService.createUser(request);
    }

    @GetMapping("/users")
    @Operation(summary = "List all accounts (ADMIN)")
    public List<UserResponse> getAllUsers() {
        return authService.getAllUsers();
    }

    @GetMapping("/users/{id}")
    @Operation(summary = "Get an account by id (ADMIN or the account owner)")
    public UserResponse getUserById(@PathVariable Long id) {
        return authService.getUserById(id);
    }

    @PutMapping("/users/{id}")
    @Operation(summary = "Update an account (ADMIN or the account owner)", description = "Only an administrator can change the enabled flag or update another account.")
    public UserResponse updateUser(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request) {
        return authService.updateUser(id, request);
    }

    @DeleteMapping("/users/{id}")
    @Operation(summary = "Delete an account (ADMIN)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Account deleted"),
            @ApiResponse(responseCode = "400", description = "Cannot delete your own account"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        authService.deleteUser(id);
        return ResponseEntity.noContent().build();
    }
}
