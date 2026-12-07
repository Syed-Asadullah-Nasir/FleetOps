package com.fleetops.domain.model;

import com.fleetops.domain.enums.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.ObjectStreamField;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/** A user account: Administrator, Dispatcher or Vessel Operator (FR-01 to FR-05). */
@Entity
@Table(name = "users")
public class User implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private int userId;

    @Column(name = "username", nullable = false, length = 50, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /** Creates an empty User. */
    public User() {
    }

    /** Creates an active account. */
    public User(String username, String passwordHash, String fullName, Role role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.createdAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the user is saved). */
    public int getUserId() {
        return userId;
    }

    /** Sets the id (0 until the user is saved). */
    public void setUserId(int userId) {
        this.userId = userId;
    }

    /** Returns the login name. */
    public String getUsername() {
        return username;
    }

    /** Sets the login name. */
    public void setUsername(String username) {
        this.username = username;
    }

    /** Returns the salted password hash (never the plain password). */
    public String getPasswordHash() {
        return passwordHash;
    }

    /** Sets the salted password hash (never the plain password). */
    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** Returns the full name. */
    public String getFullName() {
        return fullName;
    }

    /** Sets the full name. */
    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    /** Returns the role. */
    public Role getRole() {
        return role;
    }

    /** Sets the role. */
    public void setRole(Role role) {
        this.role = role;
    }

    /** Returns whether the account may log in. */
    public boolean isActive() {
        return active;
    }

    /** Sets whether the account may log in. */
    public void setActive(boolean active) {
        this.active = active;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns when the account was created. */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Sets when the account was created. */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** Returns the number of failed login attempts in a row (NFR-27). */
    public int getFailedAttempts() {
        return failedAttempts;
    }

    /** Sets the number of failed login attempts in a row (NFR-27). */
    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    /** Returns until when the account is blocked, or null if it is not blocked. */
    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    /** Sets until when the account is blocked, or null if it is not blocked. */
    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    @Serial
    private static final ObjectStreamField[] serialPersistentFields = {
        new ObjectStreamField("userId", int.class),
        new ObjectStreamField("username", String.class),
        new ObjectStreamField("fullName", String.class),
        new ObjectStreamField("role", Role.class),
        new ObjectStreamField("active", boolean.class),
        new ObjectStreamField("version", int.class),
        new ObjectStreamField("createdAt", LocalDateTime.class),
        new ObjectStreamField("failedAttempts", int.class),
        new ObjectStreamField("lockedUntil", LocalDateTime.class),
    };

    /** Tells whether the user has the given role. */
    public boolean hasRole(Role role) {
        return this.role == role;
    }

    /** Tells whether the account is blocked after too many failed logins (NFR-27). */
    public boolean isLocked(LocalDateTime now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof User other)) {
            return false;
        }
        return userId != 0 && userId == other.getUserId();
    }

    @Override
    public int hashCode() {
        return User.class.getSimpleName().hashCode();
    }
}
