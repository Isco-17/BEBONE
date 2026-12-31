package com.bebone.users;

import com.bebone.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Users and Roles", description = "User account administration and role assignments")
public class UserController {
    private final UserService service;

    public UserController(UserService service) { this.service = service; }

    @GetMapping("/users")
    @Operation(summary = "List users (permission: user:read)")
    public PageResponse<UserDtos.UserResponse> list(
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "username", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(q, pageable);
    }

    @GetMapping("/users/{id}")
    @Operation(summary = "Get a user by ID (permission: user:read)")
    public UserDtos.UserResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user with role assignments (permission: user:manage)")
    public UserDtos.UserResponse create(@Valid @RequestBody UserDtos.CreateUserRequest request) {
        return service.create(request);
    }

    @PostMapping("/users/{id}/deactivate")
    @Operation(summary = "Deactivate a user and revoke active tokens (permission: user:manage)")
    public UserDtos.UserResponse deactivate(@PathVariable Long id) { return service.deactivate(id); }

    @PostMapping("/users/{id}/activate")
    @Operation(summary = "Activate a user (permission: user:manage)")
    public UserDtos.UserResponse activate(@PathVariable Long id) { return service.activate(id); }

    @PutMapping("/users/{id}/roles")
    @Operation(summary = "Replace a user's role assignments (permission: user:manage)")
    public UserDtos.UserResponse replaceRoles(@PathVariable Long id,
            @Valid @RequestBody List<UserDtos.RoleAssignmentRequest> assignments) {
        return service.replaceRoles(id, assignments);
    }

    @GetMapping("/roles")
    @Operation(summary = "List roles and their permissions (permission: role:read)")
    public List<UserDtos.RoleResponse> roles() { return service.listRoles(); }

    @GetMapping("/permissions")
    @Operation(summary = "List all permissions (permission: role:read)")
    public List<UserDtos.PermissionResponse> permissions() { return service.listPermissions(); }

    @PutMapping("/users/{id}")
    @Operation(summary = "Update user profile details (permission: user:manage)")
    public UserDtos.UserResponse update(@PathVariable Long id,
            @Valid @RequestBody UserDtos.UpdateUserRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/users/{id}/password")
    @Operation(summary = "Change own password (with current password) or reset another user's password (user:manage)")
    public com.bebone.security.AuthDtos.MessageResponse changePassword(@PathVariable Long id,
            @Valid @RequestBody com.bebone.security.AuthDtos.ChangePasswordRequest request) {
        return service.changePassword(id, request);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a custom role (permission: role:manage)")
    public UserDtos.RoleResponse createRole(@Valid @RequestBody UserDtos.CreateRoleRequest request) {
        return service.createRole(request);
    }

    @PutMapping("/roles/{id}")
    @Operation(summary = "Update role details and optionally permissions (permission: role:manage)")
    public UserDtos.RoleResponse updateRole(@PathVariable Long id,
            @Valid @RequestBody UserDtos.UpdateRoleRequest request) {
        return service.updateRole(id, request);
    }

    @PutMapping("/roles/{id}/permissions")
    @Operation(summary = "Replace a role's permission matrix (permission: role:manage)")
    public UserDtos.RoleResponse replaceRolePermissions(@PathVariable Long id,
            @Valid @RequestBody UserDtos.RolePermissionsRequest request) {
        return service.replaceRolePermissions(id, request);
    }
}
