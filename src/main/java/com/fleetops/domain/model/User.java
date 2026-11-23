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

/**
 * A user account: Administrator, Dispatcher or Vessel Operator (FR-01 to FR-05).
 *
 * <p>The password is only ever kept as a salted hash (NFR-10). The hash is left out when a user
 * is serialized, so exported reports and snapshots never contain it.
 */
@Entity
@Table(name = "users")
public class User implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the user is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private int userId;

    /** The login name. */
    @Column(name = "username", nullable = false, length = 50, unique = true)
    private String username;

    /** The salted password hash (never the plain password). */
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    /** The full name. */
    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    /** The role. */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    /** Whether the account may log in. */
    @Column(name = "active", nullable = false)
    private boolean active = true;

    /** The optimistic-locking version. */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    /** When the account was created. */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** The number of failed login attempts in a row (NFR-27). */
    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    /** Until when the account is blocked, or null if it is not blocked. */
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /**
     * Creates an empty User. Needed by Hibernate; use the other constructor in code.
     */
    public User() {
    }

    /**
     * Creates an active account.
     *
     * @param username the login name
     * @param passwordHash the salted password hash
     * @param fullName the full name
     * @param role the role
     */
    public User(String username, String passwordHash, String fullName, Role role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.createdAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the user is saved).
     *
     * @return the id (0 until the user is saved)
     */
    public int getUserId() {
        return userId;
    }

    /**
     * Sets the id (0 until the user is saved).
     *
     * @param userId the id (0 until the user is saved)
     */
    public void setUserId(int userId) {
        this.userId = userId;
    }

    /**
     * Returns the login name.
     *
     * @return the login name
     */
    public String getUsername() {
        return username;
    }

    /**
     * Sets the login name.
     *
     * @param username the login name
     */
    public void setUsername(String username) {
        this.username = username;
    }

    /**
     * Returns the salted password hash (never the plain password).
     *
     * @return the salted password hash (never the plain password)
     */
    public String getPasswordHash() {
        return passwordHash;
    }

    /**
     * Sets the salted password hash (never the plain password).
     *
     * @param passwordHash the salted password hash (never the plain password)
     */
    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /**
     * Returns the full name.
     *
     * @return the full name
     */
    public String getFullName() {
        return fullName;
    }

    /**
     * Sets the full name.
     *
     * @param fullName the full name
     */
    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    /**
     * Returns the role.
     *
     * @return the role
     */
    public Role getRole() {
        return role;
    }

    /**
     * Sets the role.
     *
     * @param role the role
     */
    public void setRole(Role role) {
        this.role = role;
    }

    /**
     * Returns whether the account may log in.
     *
     * @return whether the account may log in
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Sets whether the account may log in.
     *
     * @param active whether the account may log in
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * Returns the optimistic-locking version.
     *
     * @return the optimistic-locking version
     */
    public int getVersion() {
        return version;
    }

    /**
     * Sets the optimistic-locking version.
     *
     * @param version the optimistic-locking version
     */
    public void setVersion(int version) {
        this.version = version;
    }

    /**
     * Returns when the account was created.
     *
     * @return when the account was created
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Sets when the account was created.
     *
     * @param createdAt when the account was created
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * Returns the number of failed login attempts in a row (NFR-27).
     *
     * @return the number of failed login attempts in a row (NFR-27)
     */
    public int getFailedAttempts() {
        return failedAttempts;
    }

    /**
     * Sets the number of failed login attempts in a row (NFR-27).
     *
     * @param failedAttempts the number of failed login attempts in a row (NFR-27)
     */
    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    /**
     * Returns until when the account is blocked, or null if it is not blocked.
     *
     * @return until when the account is blocked, or null if it is not blocked
     */
    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    /**
     * Sets until when the account is blocked, or null if it is not blocked.
     *
     * @param lockedUntil until when the account is blocked, or null if it is not blocked
     */
    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    /** Every field except passwordHash is serialized. */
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

    /**
     * Tells whether the user has the given role.
     *
     * @param role the role to check
     * @return {@code true} if the user's role is {@code role}
     */
    public boolean hasRole(Role role) {
        return this.role == role;
    }

    /**
     * Tells whether the account is blocked after too many failed logins (NFR-27). The block ends exactly at
     * {@code lockedUntil}: at that moment the account may log in again.
     *
     * @param now the current time, taken from the caller's clock
     * @return {@code true} while {@code now} is before {@code lockedUntil}
     */
    public boolean isLocked(LocalDateTime now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved User objects with the same id
     */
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

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return User.class.getSimpleName().hashCode();
    }
}
