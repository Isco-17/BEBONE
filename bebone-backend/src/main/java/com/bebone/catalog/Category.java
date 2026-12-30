package com.bebone.catalog;

import jakarta.persistence.*;

@Entity
@Table(name = "categories")
public class Category {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 40)
    private String code;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(name = "parent_id")
    private Long parentId;
    @Column(nullable = false)
    private boolean active = true;

    protected Category() {}

    public Category(String code, String name, Long parentId) {
        this.code = code;
        this.name = name;
        this.parentId = parentId;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public Long getParentId() { return parentId; }
    public boolean isActive() { return active; }

    public void update(String name, Long parentId) {
        this.name = name;
        this.parentId = parentId;
    }

    public void setActive(boolean active) { this.active = active; }
}
