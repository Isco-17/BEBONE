package com.bebone.users;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import com.bebone.locations.Location;
import com.bebone.locations.LocationRepository;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PasswordPolicy;
import com.bebone.security.RefreshTokenService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class UserService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final LocationRepository locations;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final AuditService auditService;

    public UserService(UserRepository users, RoleRepository roles, UserRoleRepository userRoles,
                       LocationRepository locations, PasswordEncoder passwordEncoder,
                       RefreshTokenService refreshTokens, AuditService auditService) {
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.locations = locations;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.auditService = auditService;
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
