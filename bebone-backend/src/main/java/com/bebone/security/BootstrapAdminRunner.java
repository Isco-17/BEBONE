package com.bebone.security;

import com.bebone.audit.AuditService;
import com.bebone.users.Role;
import com.bebone.users.RoleRepository;
import com.bebone.users.User;
import com.bebone.users.UserRepository;
import com.bebone.users.UserRole;
import com.bebone.users.UserRoleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Component
public class BootstrapAdminRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

    private final boolean enabled;
    private final String username;
    private final String password;
    private final String fullName;
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final AuditService auditService;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    public BootstrapAdminRunner(
            @Value("${bebone.security.bootstrap.enabled:false}") boolean enabled,
            @Value("${bebone.security.bootstrap.username:}") String username,
            @Value("${bebone.security.bootstrap.password:}") String password,
            @Value("${bebone.security.bootstrap.full-name:System Administrator}") String fullName,
            UserRepository users, RoleRepository roles, UserRoleRepository userRoles,
            AuditService auditService,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        this.enabled = enabled;
        this.username = username;
        this.password = password;
        this.fullName = fullName;
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("Administrator bootstrap is disabled");
            return;
        }
        if (users.count() > 0) {
            log.info("Users already exist; skipping administrator bootstrap");
            return;
        }
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException("Bootstrap enabled but username or password is missing");
        }
        PasswordPolicy.validate(password);
        Role adminRole = roles.findByCode("SYSTEM_ADMINISTRATOR")
                .orElseThrow(() -> new IllegalStateException("SYSTEM_ADMINISTRATOR role not seeded"));
        User admin = users.save(new User(username.trim(), null, passwordEncoder.encode(password), fullName.trim()));
        userRoles.save(new UserRole(admin, adminRole, UserRole.ScopeType.GLOBAL, null));
        auditService.record(admin.getId(), admin.getUsername(), "USER_BOOTSTRAPPED", "USER",
                String.valueOf(admin.getId()), "Initial administrator account created",
                Map.of("username", admin.getUsername(), "role", adminRole.getCode()));
        log.info("Initial administrator '{}' created with GLOBAL scope", admin.getUsername());
    }
}
