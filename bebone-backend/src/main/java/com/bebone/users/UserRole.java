package com.bebone.users;

import com.bebone.locations.Location;
import jakarta.persistence.*;

@Entity
@Table(name = "user_roles")
public class UserRole {
    public enum ScopeType { GLOBAL, LOCATION }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private Role role;
    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 20)
    private ScopeType scopeType;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "scope_id")
    private Location location;

    protected UserRole() {}

    public UserRole(User user, Role role, ScopeType scopeType, Location location) {
        this.user = user;
        this.role = role;
        this.scopeType = scopeType;
        this.location = location;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Role getRole() { return role; }
    public ScopeType getScopeType() { return scopeType; }
    public Location getLocation() { return location; }
    public Long getScopeId() { return location == null ? null : location.getId(); }
}
