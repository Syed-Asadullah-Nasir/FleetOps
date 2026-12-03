package com.fleetops.ui.common;

import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import java.awt.event.HierarchyEvent;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** Reloads a part of a screen when the services announce a change (FR-43, NFR-02). */
public final class EventReload implements FleetEventListener {

    public static final int DELAY_MS = 200;

    private final FleetEventPublisher publisher;
    private final Set<FleetEventType> types;
    private final Timer timer;
    private boolean subscribed;

    private EventReload(FleetEventPublisher publisher, Set<FleetEventType> types, Runnable reload) {
        this.publisher = publisher;
        this.types = EnumSet.copyOf(types);
        this.timer = new Timer(DELAY_MS, e -> reload.run());
        this.timer.setRepeats(false);
    }

    /** Makes a component reload while it is on screen. */
    public static EventReload attach(JComponent owner, FleetEventPublisher publisher, Runnable reload,
            FleetEventType... types) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(reload, "reload");
        if (types.length == 0) {
            throw new IllegalArgumentException("At least one event type is needed");
        }
        EventReload result = new EventReload(publisher, Set.of(types), reload);
        owner.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                result.follow(owner.isShowing());
            }
        });
        result.follow(owner.isShowing());
        return result;
    }

    private void follow(boolean showing) {
        if (publisher == null || showing == subscribed) {
            return;
        }
        subscribed = showing;
        if (showing) {
            publisher.subscribe(this);
        } else {
            publisher.unsubscribe(this);
            timer.stop();
        }
    }

    /** Returns whether the reload is listening to the publisher now. */
    public boolean isSubscribed() {
        return subscribed;
    }

    /** Returns the event types that cause a reload. */
    public Set<FleetEventType> types() {
        return EnumSet.copyOf(types);
    }

    @Override
    public void onEvent(FleetEvent fleetEvent) {
        if (fleetEvent != null && types.contains(fleetEvent.getType())) {
            SwingUtilities.invokeLater(timer::restart);
        }
    }
}
