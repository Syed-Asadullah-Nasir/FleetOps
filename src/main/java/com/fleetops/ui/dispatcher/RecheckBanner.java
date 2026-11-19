package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.ErrorMessages;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/**
 * The banner above the Dispatcher tabs that offers a recalculation of the voyages that are held or have no
 * route (FR-73). It asks {@link VoyageService#voyagesToRecheck()} when the screen opens and after every
 * restricted-area change, so changes an Administrator made while no Dispatcher was logged in are covered.
 * While it is shown it also follows voyage changes, so a voyage that got a route leaves it.
 *
 * <p>"Recalculate all" calls {@link VoyageService#recalculate(int)} for each voyage in the background and shows
 * what happened to each; a voyage that still has no route stays held. "Dismiss" hides the banner until the
 * next area change.
 */
public class RecheckBanner extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 900;

    private final transient VoyageService voyages;
    private final transient Runnable onRecalculated;
    private final WrappedLabel text = new WrappedLabel(" ", TEXT_WIDTH);
    private final JButton recalculateButton = UiKit.primary("Recalculate all");
    private final JButton showButton = UiKit.secondary("Show in Voyages");
    private final JButton dismissButton = UiKit.secondary("Dismiss");
    private transient List<Voyage> shown = List.of();

    /**
     * Creates the banner, hidden until voyages are found. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param events where the services announce changes; {@code null} for tests
     * @param showInVoyages opens the held and blocked voyages in the Voyages tab
     * @param onRecalculated runs after a recalculation, so the lists and the map are refreshed
     */
    public RecheckBanner(VoyageService voyages, FleetEventPublisher events, Runnable showInVoyages,
            Runnable onRecalculated) {
        super(new BorderLayout(12, 0));
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.onRecalculated = Objects.requireNonNull(onRecalculated, "onRecalculated");
        Objects.requireNonNull(showInVoyages, "showInVoyages");
        setBackground(new java.awt.Color(0xFF, 0xF4, 0xE5));
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(8, 14, 8, 14)));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(recalculateButton);
        buttons.add(showButton);
        buttons.add(dismissButton);
        add(text, BorderLayout.CENTER);
        add(buttons, BorderLayout.EAST);
        setVisible(false);

        recalculateButton.addActionListener(e -> recalculateAll());
        showButton.addActionListener(e -> showInVoyages.run());
        dismissButton.addActionListener(e -> setVisible(false));
        EventReload.attach(this, events, this::reload, FleetEventType.ZONE_CHANGED);
        EventReload.attach(this, events, () -> {
            if (isVisible()) {
                reload();
            }
        }, FleetEventType.VOYAGE_CHANGED);
    }

    /** Asks the service for the held and route-less voyages in the background and shows them if there are any. */
    public void reload() {
        UiKit.run(this, voyages::voyagesToRecheck, this::show);
    }

    private void show(List<Voyage> found) {
        shown = found;
        if (found.isEmpty()) {
            setVisible(false);
            return;
        }
        text.setPlainText(DispatcherText.recheck(found));
        setVisible(true);
        revalidate();
    }

    /** Recalculates every listed voyage (FR-30, FR-73) and says what happened to each. */
    public void recalculateAll() {
        List<Integer> ids = shown.stream().map(Voyage::getVoyageId).toList();
        if (ids.isEmpty()) {
            return;
        }
        recalculateButton.setEnabled(false);
        UiKit.run(this, () -> {
            List<String> lines = new ArrayList<>();
            for (int id : ids) {
                try {
                    lines.add(DispatcherText.recalculated(voyages.recalculate(id)));
                } catch (FleetOpsException e) {
                    lines.add("V-" + id + ": " + ErrorMessages.messageFor(e));
                }
            }
            return String.join("\n", lines);
        }, summary -> {
            onRecalculated.run();
            reload();
            UiKit.info(this, summary);
        }, () -> recalculateButton.setEnabled(true));
    }

    /** @return the text of the banner, or an empty text while it is hidden, for tests */
    String text() {
        return isVisible() ? DispatcherText.recheck(shown) : "";
    }
}
