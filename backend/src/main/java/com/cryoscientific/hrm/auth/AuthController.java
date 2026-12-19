package com.cryoscientific.hrm.auth;

import com.cryoscientific.hrm.audit.AuditService;
import com.cryoscientific.hrm.common.ApiException;
import com.cryoscientific.hrm.employee.EmployeeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    // --- DTOs (clean input/output contracts) ---
    public record LoginRequest(@NotBlank String identifier, @NotBlank String password) {}
    public record UserResponse(String id, String username, String email, Role role, String employeeId,
                               boolean mustChangePassword, Instant lastLoginAt) {
        static UserResponse from(User u) {
            return new UserResponse(u.getId(), u.getUsername(), u.getEmail(), u.getRole(),
                    u.getEmployeeId(), u.isMustChangePassword(), u.getLastLoginAt());
        }
    }
    public record LoginResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {}
    public record CreateUserRequest(
            @NotBlank @Size(min = 3, max = 50) String username,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotNull Role role,
            String employeeId
    ) {}
    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword
    ) {}

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        String id = request.identifier().trim().toLowerCase(Locale.ROOT);
        User user = (id.contains("@") ? userRepository.findByEmail(id) : userRepository.findByUsername(id))
                .or(() -> userRepository.findByUsername(request.identifier().trim()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username/email or password."));

        if (!user.isActive()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Account is deactivated.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username/email or password.");
        }

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        UserPrincipal actor = new UserPrincipal(user.getId(), user.getUsername(), user.getEmail(), user.getRole(), user.getEmployeeId());
        auditService.record(actor, "AUTH_LOGIN", "users", user.getId(),
                Map.of("summary", user.getUsername() + " logged in", "username", user.getUsername()));

        String token = jwtService.generateToken(user);
        return new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), UserResponse.from(user));
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal != null) {
            auditService.record(principal, "AUTH_LOGOUT", "users", principal.id(),
                    Map.of("summary", principal.username() + " logged out", "username", principal.username()));
        }
        return Map.of("message", "Logged out successfully.");
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> ApiException.notFound("User not found."));
        return UserResponse.from(user);
    }

    @PostMapping("/change-password")
    public Map<String, String> changePassword(@AuthenticationPrincipal UserPrincipal principal,
                                              @Valid @RequestBody ChangePasswordRequest request) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> ApiException.notFound("User not found."));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        userRepository.save(user);

        auditService.record(principal, "PASSWORD_CHANGED", "users", user.getId(),
                Map.of("summary", principal.username() + " changed their password"));
        return Map.of("message", "Password updated successfully.");
    }

    /** HR_ADMIN only — list all user accounts (without password hashes) */
    @GetMapping("/users")
    public java.util.List<UserResponse> listUsers() {
        return userRepository.findAll().stream().map(UserResponse::from).toList();
    }

    /** HR_ADMIN only (enforced in SecurityConfig) — creates EMPLOYEE or HR_ADMIN login accounts */
    @PostMapping("/users")
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request,
                                                   @AuthenticationPrincipal UserPrincipal actor) {
        String username = request.username().trim().toLowerCase(Locale.ROOT);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String employeeId = (request.employeeId() == null || request.employeeId().isBlank())
                ? null
                : request.employeeId().trim().toUpperCase(Locale.ROOT);

        if (request.role() == Role.EMPLOYEE) {
            if (employeeId == null) {
                throw ApiException.badRequest("employeeId is required when creating an EMPLOYEE account.");
            }
            if (!employeeRepository.existsByEmployeeId(employeeId)) {
                throw ApiException.badRequest("No employee record found with employeeId: " + employeeId);
            }
        }
        if (userRepository.existsByUsername(username)) {
            throw ApiException.conflict("Username already exists: " + username);
        }
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("Email already exists: " + email);
        }
        if (employeeId != null && userRepository.existsByEmployeeId(employeeId)) {
            throw ApiException.conflict("An account is already linked to employeeId: " + employeeId);
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(request.role())
                .employeeId(employeeId)
                .active(true)
                .mustChangePassword(true)
                .createdAt(Instant.now())
                .build();

        User saved = userRepository.save(user);
        auditService.record(actor, "USER_CREATED", "users", saved.getId(),
                Map.of("summary", "Created login account for " + saved.getUsername(), "role", saved.getRole().name()));
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(saved));
    }
}
