package com.fleetops.repository;

import com.fleetops.domain.enums.ChangeSource;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** A cheap fingerprint of the stored data, used to detect changes. */
public final class ChangeStamp {

    private final Map<ChangeSource, Mark> marks;

    /** Creates a stamp. */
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

    /** Returns the fingerprint of one group. */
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

    /** The fingerprint of one group of records. */
    public record Mark(long count, long maxId, String changes) {

        public static final Mark EMPTY = new Mark(0, 0, "0");

        /** Creates a mark. */
        public Mark {
            Objects.requireNonNull(changes, "changes");
        }
    }
}
