package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import java.awt.GraphicsEnvironment;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class EventReloadTest {

    private final AtomicInteger reloads = new AtomicInteger();

    private EventReload attach(FleetEventPublisher publisher) throws Exception {
        EventReload[] result = new EventReload[1];
        SwingUtilities.invokeAndWait(() -> result[0] = EventReload.attach(new JPanel(), publisher,
                reloads::incrementAndGet, FleetEventType.ALERT_RAISED, FleetEventType.ZONE_CHANGED));
        return result[0];
    }

    @Test
    void aBurstOfEventsGivesOneReload() throws Exception {
        EventReload reload = attach(null);

        for (int i = 0; i < 5; i++) {
            reload.onEvent(new FleetEvent(FleetEventType.ALERT_RAISED, "alert " + i));
        }
        reload.onEvent(new FleetEvent(FleetEventType.ZONE_CHANGED, "zone"));

        Ui.waitFor(() -> reloads.get() == 1);
        Thread.sleep(EventReload.DELAY_MS * 2L);
        assertEquals(1, reloads.get());
    }

    @Test
    void otherEventTypesAreIgnored() throws Exception {
        EventReload reload = attach(null);

        reload.onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, "vessel"));
        reload.onEvent(null);

        Thread.sleep(EventReload.DELAY_MS * 2L);
        SwingUtilities.invokeAndWait(() -> { });
        assertEquals(0, reloads.get());
        assertEquals(java.util.Set.of(FleetEventType.ALERT_RAISED, FleetEventType.ZONE_CHANGED), reload.types());
    }

    @Test
    void atLeastOneTypeIsNeeded() {
        assertThrows(IllegalArgumentException.class, () -> EventReload.attach(new JPanel(), null, () -> { }));
    }

    @Test
    void itListensOnlyWhileTheComponentIsShown() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");
        FleetEventPublisher publisher = new FleetEventPublisher();
        JPanel panel = new JPanel();
        JFrame[] frame = new JFrame[1];
        EventReload[] reload = new EventReload[1];
        SwingUtilities.invokeAndWait(() -> {
            reload[0] = EventReload.attach(panel, publisher, reloads::incrementAndGet, FleetEventType.ZONE_CHANGED);
            assertFalse(reload[0].isSubscribed());
            frame[0] = new JFrame();
            frame[0].add(panel);
            frame[0].pack();
            frame[0].setVisible(true);
        });
        try {
            Ui.waitFor(() -> reload[0].isSubscribed());
            publisher.publish(new FleetEvent(FleetEventType.ZONE_CHANGED, "zone"));
            Ui.waitFor(() -> reloads.get() == 1);

            SwingUtilities.invokeAndWait(() -> frame[0].setVisible(false));
            Ui.waitFor(() -> !reload[0].isSubscribed());
            publisher.publish(new FleetEvent(FleetEventType.ZONE_CHANGED, "zone"));
            Thread.sleep(EventReload.DELAY_MS * 2L);
            assertEquals(1, reloads.get());
            assertTrue(reloads.get() > 0);
        } finally {
            SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        }
    }
}
