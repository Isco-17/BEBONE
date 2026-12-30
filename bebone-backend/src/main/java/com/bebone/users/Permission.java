package com.bebone.users;

import jakarta.persistence.*;

@Entity
@Table(name = "permissions")
public class Permission {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 80)
    private String code;
    @Column(length = 300)
    private String description;

    protected Permission() {}

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getDescription() { return description; }
}
