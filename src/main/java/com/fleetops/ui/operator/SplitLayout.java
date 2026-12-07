package com.fleetops.ui.operator;

import java.awt.Component;
import java.util.Objects;
import java.util.function.IntSupplier;
import javax.swing.JSplitPane;

final class SplitLayout {

    private SplitLayout() {
    }

    static void keepShare(JSplitPane pane, double share) {
        follow(pane, () -> (int) Math.round(length(pane) * share));
    }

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
        // Swing also moves the divider during layout, so only the operator's own actions count.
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

    static void reapply(JSplitPane pane) {
        if (pane.getClientProperty(REAPPLY) instanceof Runnable place) {
            place.run();
        }
    }
}
