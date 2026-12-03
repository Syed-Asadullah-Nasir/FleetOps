package com.fleetops.repository;

import com.fleetops.domain.model.User;

/** Storage of user accounts (FR-01 to FR-06). */
public interface UserRepository extends Repository<User, Integer> {

    /** Finds an account by its login name. */
    User findByUsername(String username);
}
