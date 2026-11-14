package com.fleetops.repository;

import com.fleetops.domain.model.User;

/**
 * Storage of user accounts (FR-01 to FR-06).
 */
public interface UserRepository extends Repository<User, Integer> {

    /**
     * Finds an account by its login name. Whether upper and lower case letters are told apart
     * depends on the database; MySQL does not tell them apart by default.
     *
     * @param username the login name
     * @return the user, or {@code null} if there is none with this name
     */
    User findByUsername(String username);
}
