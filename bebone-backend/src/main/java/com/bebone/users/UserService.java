package com.bebone.users;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.common.ForbiddenException;
import com.bebone.locations.Location;
import com.bebone.locations.LocationRepository;
import com.bebone.security.AuthDtos;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PasswordPolicy;
import com.bebone.security.PermissionGuard;
import com.bebone.security.RefreshTokenService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@Transactional
public class UserService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PermissionRepository permissionRepo;
    private final UserRoleRepository userRoles;
    private final LocationRepository locations;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final AuditService auditService;
    private final PermissionGuard permissions;

    public UserService(UserRepository users, RoleRepository roles, PermissionRepository permissionRepo,
                       UserRoleRepository userRoles, LocationRepository locations,
                       PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens,
                       AuditService auditService, PermissionGuard permissions) {
        this.users = users;
        this.roles = roles;
        this.permissionRepo = permissionRepo;
        this.userRoles = userRoles;
        this.locations = locations;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.auditService = auditService;
        this.permissions = permissions;
    }

    @PreAuthorize("@permissions.has('user:read')")
    @Transactional(readOnly = true)
    public PageResponse<UserDtos.UserResponse> list(String q, Pageable pageable) {
        Page<User> page = (q == null || q.isBlank())
                ? users.findAll(pageable)
                : users.findByUsernameContainingIgnoreCaseOrFullNameContainingIgnoreCase(q, q, pageable);
        return PageResponse.of(page.map(u -> UserDtos.UserResponse.from(u, userRoles.findByUserId(u.getId()))));
    }

    @PreAuthorize("@permissions.has('user:read')")
    @Transactional(readOnly = true)
    public UserDtos.UserResponse get(Long id) {
        return UserDtos.UserResponse.from(requireUser(id), userRoles.findByUserId(id));
    }

    @PreAuthorize("@permissions.has('role:read')")
    @Transactional(readOnly = true)
    public List<UserDtos.RoleResponse> listRoles() {
        return roles.findAllByOrderByCodeAsc().stream().map(UserDtos.RoleResponse::from).toList();
    }

    @PreAuthorize("@permissions.has('user:manage')")
    public UserDtos.UserResponse create(UserDtos.CreateUserRequest request) {
        String username = request.username().trim();
        if (users.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("Username already exists");
        }
        if (request.email() != null && !request.email().isBlank() && users.existsByEmailIgnoreCase(request.email())) {
            throw new ConflictException("Email already exists");
        }
        PasswordPolicy.validate(request.password());
        List<UserRole> assignments = resolveRoles(request.roles());
        User user = users.save(new User(username, blankToNull(request.email()),
                passwordEncoder.encode(request.password()), request.fullName().trim()));
        assignments.forEach(a -> userRoles.save(new UserRole(user, a.getRole(), a.getScopeType(), a.getLocation())));
        auditService.record("USER_CREATED", "USER", String.valueOf(user.getId()), "User account created",
                Map.of("username", username, "roles", request.roles().stream()
                        .map(UserDtos.RoleAssignmentRequest::roleCode).toList()));
        return UserDtos.UserResponse.from(user, userRoles.findByUserId(user.getId()));
    }

    @PreAuthorize("@permissions.has('user:manage')")
    public UserDtos.UserResponse deactivate(Long id) {
        return changeStatus(id, User.Status.DISABLED, "USER_DEACTIVATED");
    }

    @PreAuthorize("@permissions.has('user:manage')")
    public UserDtos.UserResponse activate(Long id) {
        return changeStatus(id, User.Status.ACTIVE, "USER_ACTIVATED");
    }

    @PreAuthorize("@permissions.has('user:manage')")
    public UserDtos.UserResponse replaceRoles(Long id, List<UserDtos.RoleAssignmentRequest> assignmentsRequest) {
        User user = requireUser(id);
        if (assignmentsRequest == null || assignmentsRequest.isEmpty()) {
            throw new IllegalArgumentException("At least one role assignment is required");
        }
        List<UserRole> resolved = resolveRoles(assignmentsRequest);
        List<UserRole> current = userRoles.findByUserId(id);
        boolean removingLastGlobalAdmin = current.stream()
                .anyMatch(a -> "SYSTEM_ADMINISTRATOR".equals(a.getRole().getCode())
                        && a.getScopeType() == UserRole.ScopeType.GLOBAL)
                && resolved.stream().noneMatch(a -> "SYSTEM_ADMINISTRATOR".equals(a.getRole().getCode())
                        && a.getScopeType() == UserRole.ScopeType.GLOBAL)
                && !userRoles.existsOtherActiveGlobalAdmin("SYSTEM_ADMINISTRATOR", id);
        if (removingLastGlobalAdmin) {
            throw new ConflictException("Cannot remove the last active global System Administrator");
        }
        userRoles.deleteByUserId(id);
        userRoles.flush();
        resolved.forEach(a -> userRoles.save(new UserRole(user, a.getRole(), a.getScopeType(), a.getLocation())));
        user.invalidateTokens();
        users.save(user);
        auditService.record("USER_ROLES_UPDATED", "USER", String.valueOf(id), "User role assignments updated",
                Map.of("username", user.getUsername(), "roles", assignmentsRequest.stream()
                        .map(UserDtos.RoleAssignmentRequest::roleCode).toList()));
        return UserDtos.UserResponse.from(user, userRoles.findByUserId(id));
    }

    @PreAuthorize("@permissions.has('user:manage')")
    public UserDtos.UserResponse update(Long id, UserDtos.UpdateUserRequest request) {
        User user = requireUser(id);
        String email = blankToNull(request.email());
        String previousEmail = user.getEmail();
        if (email != null) {
            var existing = users.findByEmailIgnoreCase(email);
            if (existing.isPresent() && !existing.get().getId().equals(id)) {
                throw new ConflictException("Email already exists");
            }
        }
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        users.save(user);
        auditService.record("USER_UPDATED", "USER", String.valueOf(id), "User profile updated",
                Map.of("username", user.getUsername(),
                        "previousEmail", previousEmail == null ? "" : previousEmail,
                        "email", email == null ? "" : email));
        return UserDtos.UserResponse.from(user, userRoles.findByUserId(id));
    }

    public AuthDtos.MessageResponse changePassword(Long id, AuthDtos.ChangePasswordRequest request) {
        Long currentId = currentUserId();
        boolean self = Objects.equals(currentId, id);
        boolean admin = permissions.has("user:manage");
        if (!self && !admin) {
            throw new ForbiddenException("You can only change your own password");
        }
        PasswordPolicy.validate(request.newPassword());
        User user = requireUser(id);
        if (self) {
            if (request.currentPassword() == null
                    || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
                throw new IllegalArgumentException("Current password is incorrect");
            }
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("New password must differ from the current password");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.invalidateTokens();
        user.clearLockout();
        users.save(user);
        refreshTokens.revokeAllForUser(id);
        String action = self ? "PASSWORD_CHANGED" : "PASSWORD_RESET_BY_ADMIN";
        auditService.record(action, "SECURITY", String.valueOf(id),
                self ? "User changed own password" : "Administrator reset user password",
                Map.of("username", user.getUsername(), "targetUserId", String.valueOf(id)));
        return new AuthDtos.MessageResponse("Password updated; existing sessions have been revoked");
    }

    @PreAuthorize("@permissions.has('role:read')")
    @Transactional(readOnly = true)
    public List<UserDtos.PermissionResponse> listPermissions() {
        return permissionRepo.findAll(org.springframework.data.domain.Sort.by("code")).stream()
                .map(p -> new UserDtos.PermissionResponse(p.getId(), p.getCode(), p.getDescription()))
                .toList();
    }

    @PreAuthorize("@permissions.has('role:manage')")
    public UserDtos.RoleResponse createRole(UserDtos.CreateRoleRequest request) {
        String code = request.code().trim().toUpperCase();
        if (roles.findByCode(code).isPresent()) {
            throw new ConflictException("Role code already exists");
        }
        List<Permission> resolved = resolvePermissions(request.permissionCodes());
        Role role = roles.save(new Role(code, request.name().trim(), blankToNull(request.description())));
        role.replacePermissions(resolved);
        roles.save(role);
        auditService.record("ROLE_CREATED", "ROLE", String.valueOf(role.getId()), "Custom role created",
                Map.of("code", code, "permissions", permissionCodes(role)));
        return UserDtos.RoleResponse.from(role);
    }

    @PreAuthorize("@permissions.has('role:manage')")
    public UserDtos.RoleResponse updateRole(Long id, UserDtos.UpdateRoleRequest request) {
        Role role = roles.findById(id).orElseThrow(() -> new NotFoundException("Role not found"));
        role.updateDetails(request.name().trim(), blankToNull(request.description()));
        if (request.permissionCodes() != null) {
            applyPermissions(role, request.permissionCodes());
        }
        roles.save(role);
        auditService.record("ROLE_UPDATED", "ROLE", String.valueOf(id), "Role updated",
                Map.of("code", role.getCode(), "permissions", permissionCodes(role)));
        return UserDtos.RoleResponse.from(role);
    }

    @PreAuthorize("@permissions.has('role:manage')")
    public UserDtos.RoleResponse replaceRolePermissions(Long id, UserDtos.RolePermissionsRequest request) {
        Role role = roles.findById(id).orElseThrow(() -> new NotFoundException("Role not found"));
        List<String> before = permissionCodes(role);
        applyPermissions(role, request.permissionCodes());
        roles.save(role);
        auditService.record("ROLE_PERMISSIONS_UPDATED", "ROLE", String.valueOf(id),
                "Role permission matrix updated",
                Map.of("code", role.getCode(), "before", before, "after", permissionCodes(role)));
        return UserDtos.RoleResponse.from(role);
    }

    private void applyPermissions(Role role, List<String> codes) {
        List<Permission> resolved = resolvePermissions(codes);
        Set<String> after = resolved.stream().map(Permission::getCode).collect(java.util.stream.Collectors.toSet());
        if ("SYSTEM_ADMINISTRATOR".equals(role.getCode())
                && (!after.contains("user:manage") || !after.contains("role:manage"))) {
            throw new ConflictException("SYSTEM_ADMINISTRATOR must retain user:manage and role:manage permissions");
        }
        role.replacePermissions(resolved);
    }

    private List<Permission> resolvePermissions(List<String> codes) {
        if (codes == null) return List.of();
        Set<String> unique = new LinkedHashSet<>();
        for (String code : codes) {
            if (code != null && !code.isBlank()) unique.add(code.trim());
        }
        List<Permission> result = new ArrayList<>();
        for (String code : unique) {
            Permission permission = permissionRepo.findByCode(code)
                    .orElseThrow(() -> new IllegalArgumentException("Permission not found: " + code));
            result.add(permission);
        }
        return result;
    }

    private List<String> permissionCodes(Role role) {
        return role.getPermissions().stream().map(Permission::getCode).sorted().toList();
    }

    private UserDtos.UserResponse changeStatus(Long id, User.Status status, String action) {
        User user = requireUser(id);
        if (status == User.Status.DISABLED && currentUserId().equals(id)) {
            throw new ConflictException("You cannot deactivate your own account");
        }
        if (status == User.Status.DISABLED
                && !userRoles.existsOtherActiveGlobalAdmin("SYSTEM_ADMINISTRATOR", id)
                && userRoles.findByUserId(id).stream().anyMatch(a ->
                        "SYSTEM_ADMINISTRATOR".equals(a.getRole().getCode())
                                && a.getScopeType() == UserRole.ScopeType.GLOBAL)) {
            throw new ConflictException("Cannot deactivate the last active global System Administrator");
        }
        user.setStatus(status);
        users.save(user);
        refreshTokens.revokeAllForUser(id);
        auditService.record(action, "USER", String.valueOf(id),
                "User account " + (status == User.Status.ACTIVE ? "activated" : "deactivated"),
                Map.of("username", user.getUsername(), "status", status.name()));
        return UserDtos.UserResponse.from(user, userRoles.findByUserId(id));
    }

    private List<UserRole> resolveRoles(List<UserDtos.RoleAssignmentRequest> requests) {
        List<UserRole> resolved = new ArrayList<>();
        for (UserDtos.RoleAssignmentRequest request : requests) {
            Role role = roles.findByCode(request.roleCode())
                    .orElseThrow(() -> new IllegalArgumentException("Role not found: " + request.roleCode()));
            if (request.scopeType() == UserRole.ScopeType.GLOBAL) {
                if (request.scopeId() != null) {
                    throw new IllegalArgumentException("GLOBAL scope must not specify a location");
                }
                resolved.add(new UserRole(null, role, UserRole.ScopeType.GLOBAL, null));
            } else {
                if (request.scopeId() == null) {
                    throw new IllegalArgumentException("LOCATION scope requires a location ID");
                }
                Location location = locations.findById(request.scopeId())
                        .orElseThrow(() -> new IllegalArgumentException("Location not found"));
                resolved.add(new UserRole(null, role, UserRole.ScopeType.LOCATION, location));
            }
        }
        return resolved;
    }

    private User requireUser(Long id) {
        return users.findById(id).orElseThrow(() -> new NotFoundException("User not found"));
    }

    private Long currentUserId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details)
                ? details.userId() : null;
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
