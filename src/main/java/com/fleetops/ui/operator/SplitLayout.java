package com.fleetops.ui.operator;

import java.awt.Component;
import java.util.Objects;
import java.util.function.IntSupplier;
import javax.swing.JSplitPane;

/**
 * Keeps a divider of the Operator screen where it belongs while the window changes size, until the operator moves
 * it: then the operator's position stands. Without this, a divider placed while the window was still small would
 * drift when the window grows. Layout only.
 */
final class SplitLayout {

    private SplitLayout() {
    }

    /**
     * Makes a divider adjustable (dragged, or collapsed with its one-touch arrows) and keeps it at a share of the
     * pane until the operator moves it.
     *
     * @param pane the split pane
     * @param share where the divider sits, from 0 (all to the second side) to 1 (all to the first side)
     */
    static void keepShare(JSplitPane pane, double share) {
        follow(pane, () -> (int) Math.round(length(pane) * share));
    }

    /**
     * Makes a divider adjustable and keeps the first side at its preferred size until the operator moves it, for
     * example the actions card, which needs the height of its form.
     *
     * @param pane the split pane
     */
    static void keepPreferredFirst(JSplitPane pane) {
        Component first = pane.getLeftComponent();
        follow(pane, () -> pane.getOrientation() == JSplitPane.HORIZONTAL_SPLIT ? first.getPreferredSize().width
                : first.getPreferredSize().height);
    }

    private static int length(JSplitPane pane) {
        int size = pane.getOrientation() == JSplitPane.HORIZONTAL_SPLIT ? pane.getWidth() : pane.getHeight();
        return Math.max(0, size - pane.getDividerSize());
    }

    private static void follow(JSplitPane pane, IntSupplier location) {
        Objects.requireNonNull(pane, "pane");
        pane.setOneTouchExpandable(true);
        pane.setContinuousLayout(true);
        boolean[] movedByUser = new boolean[1];
        // Swing moves the divider itself while it lays the pane out, so only the operator's own actions count: a
        // drag of the divider or a click on its one-touch arrows
        if (pane.getUI() instanceof javax.swing.plaf.basic.BasicSplitPaneUI ui && ui.getDivider() != null) {
            ui.getDivider().addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseReleased(java.awt.event.MouseEvent e) {
                    movedByUser[0] = true;
                }
            });
            for (Component child : ui.getDivider().getComponents()) {
                if (child instanceof javax.swing.AbstractButton arrow) {
                    arrow.addActionListener(e -> movedByUser[0] = true);
                }
            }
        }
        Runnable place = () -> {
            if (!movedByUser[0] && length(pane) > 0) {
                pane.setDividerLocation(Math.min(location.getAsInt(), length(pane)));
            }
        };
        pane.putClientProperty(REAPPLY, place);
        pane.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                place.run();
            }
        });
    }

    private static final String REAPPLY = "fleetops.splitLayout.reapply";

    /**
     * Places a divider again from its rule, for example after the open form of the actions card changed its height.
     * A divider the operator moved stays where it is.
     *
     * @param pane a pane set up by {@link #keepShare} or {@link #keepPreferredFirst}; others are left alone
     */
    static void reapply(JSplitPane pane) {
        if (pane.getClientProperty(REAPPLY) instanceof Runnable place) {
            place.run();
        }
    }
}
