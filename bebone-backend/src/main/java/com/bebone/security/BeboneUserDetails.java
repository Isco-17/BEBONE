package com.bebone.security;

import com.bebone.users.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

public record BeboneUserDetails(
    Long userId,
    String username,
    String passwordHash,
    String fullName,
    User.Status status,
    long tokenVersion,
    Set<String> permissions,
    boolean globalScope,
    Set<Long> locationScopes
) implements UserDetails {

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return permissions.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet());
    }

    @Override
    public String getUsername() { return username; }

    @Override
    public String getPassword() { return passwordHash; }

    @Override
    public boolean isAccountNonLocked() { return status == User.Status.ACTIVE; }

    @Override
    public boolean isEnabled() { return status == User.Status.ACTIVE; }
}
