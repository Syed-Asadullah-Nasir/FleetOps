package com.fleetops.ui.common;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import javax.swing.JComponent;
import javax.swing.JPanel;

/** Holds one component at a fixed width and its own height, centred in a vertical box layout. */
public class FixedWidthPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient JComponent child;
    private final int width;

    /** Creates the row. */
    public FixedWidthPanel(JComponent child, int width) {
        super(new BorderLayout());
        this.child = child;
        this.width = width;
        setOpaque(false);
        setAlignmentX(Component.CENTER_ALIGNMENT);
        add(child, BorderLayout.CENTER);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(width, child.getPreferredSize().height);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }
}
