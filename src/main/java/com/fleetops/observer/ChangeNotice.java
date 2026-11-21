package com.fleetops.observer;

import com.fleetops.domain.enums.ChangeSource;
import java.util.Objects;

/**
 * The payload of an external event (see {@link FleetEvent#external}): it says which group of records changed
 * in another window, but not which record. The screens only reload when they get such an event, so the poller
 * does not have to load the changed records itself. A new chat message is the exception: it carries the
 * {@code ChatMessage}, because the chat panels read its vessel.
 *
 * @param source the group of records that changed
 */
public record ChangeNotice(ChangeSource source) {

    /**
     * Creates a notice.
     *
     * @throws NullPointerException if {@code source} is {@code null}
     */
    public ChangeNotice {
        Objects.requireNonNull(source, "source");
    }
}
