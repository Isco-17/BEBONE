package com.bebone.users;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public final class UserDtos {
    private UserDtos() {}

    public record RoleAssignmentRequest(
        @NotBlank String roleCode,
        @NotNull UserRole.ScopeType scopeType,
        Long scopeId
    ) {}

    public record CreateUserRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{3,80}") String username,
        @Email @Size(max = 160) String email,
        @NotBlank @Size(max = 160) String fullName,
        @NotBlank String password,
        @NotEmpty List<@Valid RoleAssignmentRequest> roles
    ) {}

    public record RoleAssignmentResponse(String roleCode, UserRole.ScopeType scopeType, Long scopeId) {}

    public record UserResponse(
        Long id,
        String username,
        String email,
        String fullName,
        User.Status status,
        List<RoleAssignmentResponse> roles,
        java.time.OffsetDateTime createdAt,
        boolean mfaEnabled
    ) {
        public static UserResponse from(User user, List<UserRole> assignments) {
            return new UserResponse(user.getId(), user.getUsername(), user.getEmail(),
                    user.getFullName(), user.getStatus(),
                    assignments.stream()
                            .map(a -> new RoleAssignmentResponse(a.getRole().getCode(),
                                    a.getScopeType(), a.getScopeId()))
                            .toList(),
                    user.getCreatedAt(), user.isMfaEnabled());
        }
    }

    public record UpdateUserRequest(
        @Email @Size(max = 160) String email,
        @NotBlank @Size(max = 160) String fullName
    ) {}

    public record CreateRoleRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{2,59}") String code,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 300) String description,
        @NotNull List<@NotBlank String> permissionCodes
    ) {}

    public record UpdateRoleRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 300) String description,
        List<String> permissionCodes
    ) {}

    public record RolePermissionsRequest(@NotNull List<String> permissionCodes) {}

    public record PermissionResponse(Long id, String code, String description) {}

    public record RoleResponse(
        Long id,
        String code,
        String name,
        String description,
        List<String> permissions
    ) {
        public static RoleResponse from(Role role) {
            return new RoleResponse(role.getId(), role.getCode(), role.getName(), role.getDescription(),
                    role.getPermissions().stream().map(Permission::getCode).sorted().toList());
        }
    }
}
