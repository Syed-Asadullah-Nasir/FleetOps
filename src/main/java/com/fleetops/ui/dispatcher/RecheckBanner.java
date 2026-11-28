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
    /** Shows the text. */
    private final WrappedLabel text = new WrappedLabel(" ", TEXT_WIDTH);
    /** The summary. */
    private final javax.swing.JLabel summary = new javax.swing.JLabel(" ");
    /** The expand button. */
    private final javax.swing.JToggleButton expandButton = new javax.swing.JToggleButton();
    /** The "Recalculate all" button. */
    private final JButton recalculateButton = UiKit.primary("Recalculate all");
    /** The "Show in Voyages" button. */
    private final JButton showButton = UiKit.secondary("Show in Voyages");
    /** The "Dismiss" button. */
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
        setLayout(new BorderLayout(0, 4));
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(4, 10, 4, 14)));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(recalculateButton);
        buttons.add(showButton);
        buttons.add(dismissButton);
        // One line, collapsed by default, so the map keeps its height; the arrow shows the list of voyages.
        expandButton.setIcon(new Arrow(false));
        expandButton.setSelectedIcon(new Arrow(true));
        expandButton.setFocusable(false);
        expandButton.setBorderPainted(false);
        expandButton.setContentAreaFilled(false);
        expandButton.setToolTipText("Show or hide the voyages");
        expandButton.addActionListener(e -> setExpanded(expandButton.isSelected()));
        summary.setFont(Theme.font(java.awt.Font.BOLD, Theme.FONT_SIZE));
        JPanel line = new JPanel(new BorderLayout(6, 0));
        line.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        left.setOpaque(false);
        left.add(expandButton);
        left.add(summary);
        line.add(left, BorderLayout.CENTER);
        line.add(buttons, BorderLayout.EAST);
        add(line, BorderLayout.NORTH);
        text.setBorder(new EmptyBorder(0, 30, 2, 0));
        text.setVisible(false);
        add(text, BorderLayout.CENTER);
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
        summary.setText(DispatcherText.recheckSummary(found.size()));
        setVisible(true);
        revalidate();
    }

    /** Recalculates every listed voyage (FR-30, FR-73) and says what happened to each. */
    public void recalculateAll() {
        List<Voyage> listed = List.copyOf(shown);
        if (listed.isEmpty()) {
            return;
        }
        recalculateButton.setEnabled(false);
        UiKit.run(this, () -> {
            List<String> lines = new ArrayList<>();
            for (Voyage voyage : listed) {
                int id = voyage.getVoyageId();
                try {
                    lines.add(DispatcherText.recalculated(voyages.recalculate(id, voyage.getVersion())));
                } catch (FleetOpsException e) {
                    lines.add("V-" + id + ": " + ErrorMessages.messageFor(e));
                }
            }
            return String.join("\n", lines);
        }, result -> {
            onRecalculated.run();
            java.awt.Component owner = getTopLevelAncestor() == null ? this : getTopLevelAncestor();
            reload();
            UiKit.info(owner, result);
        }, () -> recalculateButton.setEnabled(true));
    }

    /**
     * Shows or hides the list of voyages under the one-line summary.
     *
     * @param expanded whether the list is shown
     */
    public void setExpanded(boolean expanded) {
        expandButton.setSelected(expanded);
        text.setVisible(expanded);
        revalidate();
        repaint();
    }

    /** @return whether the list of voyages is shown, for tests */
    boolean isExpanded() {
        return text.isVisible();
    }

    /** @return the one-line summary, for tests */
    String summaryText() {
        return summary.getText();
    }

    /** The small arrow of the expand toggle, drawn with Java2D. */
    private static final class Arrow implements javax.swing.Icon {

        private final boolean open;

        Arrow(boolean open) {
            this.open = open;
        }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
                double cx = x + 6;
                double cy = y + 6;
                if (open) {
                    p.moveTo(cx - 5, cy - 2);
                    p.lineTo(cx + 5, cy - 2);
                    p.lineTo(cx, cy + 4);
                } else {
                    p.moveTo(cx - 2, cy - 5);
                    p.lineTo(cx + 4, cy);
                    p.lineTo(cx - 2, cy + 5);
                }
                p.closePath();
                g2.setColor(Theme.TEXT);
                g2.fill(p);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return 12;
        }

        @Override
        public int getIconHeight() {
            return 12;
        }
    }

    /** @return the text of the banner, or an empty text while it is hidden, for tests */
    String text() {
        return isVisible() ? DispatcherText.recheck(shown) : "";
    }
}
