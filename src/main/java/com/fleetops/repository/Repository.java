package com.fleetops.repository;

import java.util.List;
import java.util.Optional;

/**
 * The basic operations every repository offers (Repository/DAO pattern, NFR-15, NFR-16).
 *
 * <p>Services depend on this interface and its sub-interfaces only, never on Hibernate or JDBC,
 * so the storage can be replaced and the services can be tested with fakes.
 *
 * @param <T> the type of object stored
 * @param <ID> the type of its id
 */
public interface Repository<T, ID> {

    /**
     * Finds one object by its id.
     *
     * @param id the id
     * @return the object, or empty if there is none with this id
     */
    Optional<T> findById(ID id);

    /**
     * Returns all stored objects.
     *
     * @return the objects, possibly empty
     */
    List<T> findAll();

    /**
     * Saves an object: a new one (id 0) is inserted and receives its id, a saved one is updated.
     *
     * @param entity the object to save
     * @return the saved object; use it instead of {@code entity} when {@code entity} was already saved before
     */
    T save(T entity);

    /**
     * Deletes the object with the given id. Does nothing if there is none.
     *
     * @param id the id
     */
    void delete(ID id);
}
