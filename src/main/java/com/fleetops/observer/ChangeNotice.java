package com.fleetops.observer;

import com.fleetops.domain.enums.ChangeSource;
import java.util.Objects;

/** Payload of an external event: which group of records changed in another window. */
public record ChangeNotice(ChangeSource source) {

    /** Creates a notice. */
    public ChangeNotice {
        Objects.requireNonNull(source, "source");
    }
}
