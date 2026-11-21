package com.fleetops.repository;

import com.fleetops.domain.enums.ChangeSource;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * A cheap fingerprint of what is stored in the database: for each group of records (see {@link ChangeSource})
 * how many there are, the highest id and a sum that moves whenever a record is changed (the sum of the
 * {@code version} column, which every save raises). Two stamps are equal exactly when nothing in the watched
 * groups was added, removed or changed between them. The change poller compares the stamp it reads now with the
 * previous one (FR-43, NFR-02).
 *
 * <p>The stamp is a value: it never changes after it is created.
 */
public final class ChangeStamp {

    private final Map<ChangeSource, Mark> marks;

    /**
     * Creates a stamp. A group that is missing from {@code marks} is treated as empty.
     *
     * @param marks the fingerprint of each group
     * @throws NullPointerException if {@code marks} or one of its keys or values is {@code null}
     */
    public ChangeStamp(Map<ChangeSource, Mark> marks) {
        Objects.requireNonNull(marks, "marks");
        Map<ChangeSource, Mark> copy = new EnumMap<>(ChangeSource.class);
        for (ChangeSource source : ChangeSource.values()) {
            copy.put(source, Objects.requireNonNullElse(marks.get(source), Mark.EMPTY));
        }
        marks.forEach((source, mark) -> {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(mark, "mark");
        });
        this.marks = copy;
    }

    /**
     * Returns the fingerprint of one group.
     *
     * @param source the group
     * @return its mark, never {@code null}
     */
    public Mark mark(ChangeSource source) {
        return marks.get(source);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChangeStamp that && marks.equals(that.marks);
    }

    @Override
    public int hashCode() {
        return marks.hashCode();
    }

    @Override
    public String toString() {
        return "ChangeStamp" + marks;
    }

    /**
     * The fingerprint of one group of records.
     *
     * @param count how many records the group has
     * @param maxId the highest id, or 0 if there is none
     * @param changes a text that changes when a record is changed, normally the sum of the version column
     */
    public record Mark(long count, long maxId, String changes) {

        /** The mark of a group with no records. */
        public static final Mark EMPTY = new Mark(0, 0, "0");

        /**
         * Creates a mark.
         *
         * @throws NullPointerException if {@code changes} is {@code null}
         */
        public Mark {
            Objects.requireNonNull(changes, "changes");
        }
    }
}
