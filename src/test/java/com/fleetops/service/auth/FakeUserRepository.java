package com.fleetops.service.auth;

import com.fleetops.domain.model.User;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.repository.UserRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * An in-memory {@link UserRepository} for service tests. Like the real one it hands out copies,
 * so a change only counts once it is saved, and it rejects a save of an old version.
 */
class FakeUserRepository implements UserRepository {

    private final Map<Integer, User> stored = new LinkedHashMap<>();
    private int nextId = 1;
    /** Optional hook that runs at the start of every save, for example to simulate a conflict. */
    Consumer<User> beforeSave = user -> { };
    int saveCount;

    @Override
    public User findByUsername(String username) {
        return stored.values().stream().filter(u -> u.getUsername().equalsIgnoreCase(username)).findFirst()
                .map(FakeUserRepository::copy).orElse(null);
    }

    @Override
    public Optional<User> findById(Integer id) {
        return Optional.ofNullable(stored.get(id)).map(FakeUserRepository::copy);
    }

    @Override
    public List<User> findAll() {
        List<User> all = new ArrayList<>();
        stored.values().forEach(u -> all.add(copy(u)));
        return all;
    }

    @Override
    public User save(User user) {
        beforeSave.accept(user);
        saveCount++;
        if (user.getUserId() == 0) {
            User created = copy(user);
            created.setUserId(nextId++);
            stored.put(created.getUserId(), created);
            user.setUserId(created.getUserId());
            return user;
        }
        User existing = stored.get(user.getUserId());
        if (existing == null || existing.getVersion() != user.getVersion()) {
            throw new ConcurrentUpdateException("User");
        }
        User updated = copy(user);
        updated.setVersion(existing.getVersion() + 1);
        stored.put(updated.getUserId(), updated);
        return copy(updated);
    }

    @Override
    public void delete(Integer id) {
        stored.remove(id);
    }

    /** Adds an account directly, bypassing the service under test. */
    User add(User user) {
        return save(user);
    }

    /** Returns what is stored for an id, without going through the service. */
    User stored(int id) {
        return copy(stored.get(id));
    }

    static User copy(User source) {
        User copy = new User();
        copy.setUserId(source.getUserId());
        copy.setUsername(source.getUsername());
        copy.setPasswordHash(source.getPasswordHash());
        copy.setFullName(source.getFullName());
        copy.setRole(source.getRole());
        copy.setActive(source.isActive());
        copy.setVersion(source.getVersion());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setFailedAttempts(source.getFailedAttempts());
        copy.setLockedUntil(source.getLockedUntil());
        return copy;
    }
}
