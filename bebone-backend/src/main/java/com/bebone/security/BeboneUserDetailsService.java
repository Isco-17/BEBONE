package com.bebone.security;

import com.bebone.users.User;
import com.bebone.users.UserRepository;
import com.bebone.users.UserRole;
import com.bebone.users.UserRoleRepository;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

@Service
public class BeboneUserDetailsService implements UserDetailsService {
    private final UserRepository users;
    private final UserRoleRepository userRoles;

    public BeboneUserDetailsService(UserRepository users, UserRoleRepository userRoles) {
        this.users = users;
        this.userRoles = userRoles;
    }

    @Override
    @Transactional(readOnly = true)
    public BeboneUserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        Set<String> permissions = new HashSet<>();
        Set<Long> locationScopes = new HashSet<>();
        boolean globalScope = false;
        for (UserRole assignment : userRoles.findByUserId(user.getId())) {
            if (assignment.getScopeType() == UserRole.ScopeType.GLOBAL) {
                globalScope = true;
            } else {
                locationScopes.add(assignment.getScopeId());
            }
            permissions.add("ROLE_" + assignment.getRole().getCode());
            assignment.getRole().getPermissions().forEach(p -> permissions.add(p.getCode()));
        }
        return new BeboneUserDetails(user.getId(), user.getUsername(), user.getPasswordHash(),
                user.getFullName(), user.getStatus(), user.getTokenVersion(),
                Set.copyOf(permissions), globalScope, Set.copyOf(locationScopes));
    }
}
