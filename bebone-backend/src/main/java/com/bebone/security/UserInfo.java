package com.bebone.security;

import java.util.List;
import java.util.Set;

public record UserInfo(
    Long id,
    String username,
    String fullName,
    List<String> roles,
    List<String> permissions,
    boolean globalScope,
    List<Long> locationScopes
) {
    public static UserInfo from(BeboneUserDetails principal, List<String> roles) {
        return new UserInfo(principal.userId(), principal.username(), principal.fullName(),
                roles, List.copyOf(principal.permissions()), principal.globalScope(),
                List.copyOf(principal.locationScopes()));
    }

    public static UserInfo from(BeboneUserDetails principal, Set<String> roles) {
        return from(principal, List.copyOf(roles));
    }
}
