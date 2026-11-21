package com.fleetops.service.sync;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.ChangeStamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Finds out what changed between two {@link ChangeStamp}s and which {@link FleetEventType} the screens listen
 * to for it (FR-43). Pure logic, no database and no threads.
 */
public final class ChangeDetector {

    private ChangeDetector() {
    }

    /**
     * Returns the groups of records whose mark differs between two stamps.
     *
     * @param before the earlier stamp
     * @param after the later stamp
     * @return the changed groups in the order of {@link ChangeSource}, empty if nothing changed
     * @throws NullPointerException if a stamp is {@code null}
     */
    public static List<ChangeSource> changed(ChangeStamp before, ChangeStamp after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        List<ChangeSource> changed = new ArrayList<>();
        for (ChangeSource source : ChangeSource.values()) {
            if (!before.mark(source).equals(after.mark(source))) {
                changed.add(source);
            }
        }
        return changed;
    }

    /**
     * Returns the event type the screens already listen to for a group of records.
     *
     * @param source the group
     * @return the event type
     * @throws NullPointerException if {@code source} is {@code null}
     */
    public static FleetEventType eventTypeOf(ChangeSource source) {
        Objects.requireNonNull(source, "source");
        return switch (source) {
            case ALERTS -> FleetEventType.ALERT_RAISED;
            case INCIDENTS, REQUESTS -> FleetEventType.INCIDENT_REPORTED;
            case CHAT -> FleetEventType.CHAT_MESSAGE;
            case VESSELS -> FleetEventType.VESSEL_MOVED;
            case VOYAGES -> FleetEventType.VOYAGE_CHANGED;
            case ZONES -> FleetEventType.ZONE_CHANGED;
            case PORTS -> FleetEventType.PORT_CHANGED;
        };
    }
}
