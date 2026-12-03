package com.fleetops.repository;

import java.util.List;
import java.util.Optional;

/** The basic operations every repository offers (Repository/DAO pattern, NFR-15, NFR-16). */
public interface Repository<T, ID> {

    /** Finds one object by its id. */
    Optional<T> findById(ID id);

    /** Returns all stored objects. */
    List<T> findAll();

    /** Saves an object: a new one (id 0) is inserted and receives its id, a saved one is updated. */
    T save(T entity);

    /** Deletes the object with the given id. */
    void delete(ID id);
}
