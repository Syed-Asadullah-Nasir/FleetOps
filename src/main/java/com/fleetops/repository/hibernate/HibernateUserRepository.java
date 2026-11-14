package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.User;
import com.fleetops.repository.UserRepository;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link UserRepository}.
 */
public class HibernateUserRepository extends HibernateRepository<User, Integer> implements UserRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateUserRepository(SessionFactory sessionFactory) {
        super(sessionFactory, User.class);
    }

    @Override
    public User findByUsername(String username) {
        return first("from User u where u.username = :username", "username", username);
    }
}
