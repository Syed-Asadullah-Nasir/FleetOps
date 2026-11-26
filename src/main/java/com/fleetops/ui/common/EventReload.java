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

/**
 * Reloads a part of a screen when the services announce a change (FR-43, NFR-02). It listens to the
 * {@link FleetEventPublisher} only while its component is on screen, so a hidden tab or a closed window
 * neither leaks nor keeps loading. Events of the chosen types are moved to the Swing thread and a burst
 * (one clock step moves every vessel) is merged into one reload by a short timer.
 *
 * <p>The reload itself is the screen's own code, normally a background call through {@link UiKit}.
 */
public final class EventReload implements FleetEventListener {

    /** How long a burst of events is merged before the reload runs, in milliseconds. */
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

    /**
     * Makes a component reload while it is on screen.
     *
     * @param owner the component; the subscription follows whether it is showing
     * @param publisher the publisher the services announce changes to; {@code null} turns the reload off
     *        (for tests)
     * @param reload runs on the Swing thread after one or more events of the chosen types
     * @param types the event types that cause a reload, at least one
     * @return the reload, so it can be triggered by hand
     */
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

    /**
     * Returns whether the reload is listening to the publisher now.
     *
     * @return whether the reload is listening to the publisher now
     */
    public boolean isSubscribed() {
        return subscribed;
    }

    /**
     * Returns the event types that cause a reload.
     *
     * @return the event types that cause a reload
     */
    public Set<FleetEventType> types() {
        return EnumSet.copyOf(types);
    }

    /**
     * Schedules a reload if the event has one of the chosen types. May be called on any thread.
     *
     * @param fleetEvent the event
     */
    @Override
    public void onEvent(FleetEvent fleetEvent) {
        if (fleetEvent != null && types.contains(fleetEvent.getType())) {
            SwingUtilities.invokeLater(timer::restart);
        }
    }
}
