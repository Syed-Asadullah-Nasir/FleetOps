package com.fleetops.service.admin;

import com.fleetops.repository.Repository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/**
 * A small in-memory {@link Repository} for service tests. Objects are kept in a list; a save of an object
 * with an id that is already there replaces it, and an object with id 0 gets the next free id.
 *
 * @param <T> the entity type
 */
class ListRepository<T> implements Repository<T, Integer> {

    final List<T> items = new ArrayList<>();
    private final ToIntFunction<T> idOf;
    private final BiConsumer<T, Integer> setId;
    private int nextId = 1;

    ListRepository(ToIntFunction<T> idOf, BiConsumer<T, Integer> setId) {
        this.idOf = idOf;
        this.setId = setId;
    }

    @Override
    public Optional<T> findById(Integer id) {
        return items.stream().filter(i -> idOf.applyAsInt(i) == id).findFirst();
    }

    @Override
    public List<T> findAll() {
        return new ArrayList<>(items);
    }

    @Override
    public T save(T entity) {
        if (idOf.applyAsInt(entity) == 0) {
            while (findById(nextId).isPresent()) {
                nextId++;
            }
            setId.accept(entity, nextId++);
            items.add(entity);
        } else {
            items.removeIf(i -> idOf.applyAsInt(i) == idOf.applyAsInt(entity));
            items.add(entity);
        }
        return entity;
    }

    @Override
    public void delete(Integer id) {
        items.removeIf(i -> idOf.applyAsInt(i) == id);
    }
}
