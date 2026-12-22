package com.marketplace.identity.model;

import com.marketplace.security.Roles;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "buyers")
public class Buyer {

    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private String roles;

    protected Buyer() {
    }

    public Buyer(String id, String email, String passwordHash, String role) {
        this(id, email, passwordHash, role, role);
    }

    public Buyer(String id, String email, String passwordHash, String role, String roles) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.roles = roles;
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    /** Rol principal, conservado por compatibilidad con clientes existentes. */
    public String getRole() {
        return role;
    }

    public List<String> getRoles() {
        return Roles.parse(roles);
    }

    public void assignRole(String normalizedRole) {
        Set<String> current = new LinkedHashSet<>(getRoles());
        current.add(normalizedRole);
        this.role = normalizedRole;
        this.roles = String.join(",", current);
    }
}
