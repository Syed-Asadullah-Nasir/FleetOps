package com.fleetops.ui.common;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Holds one component at a fixed width and its own height, centred in a vertical box layout. A box layout
 * puts components with different alignments at different places, so every row of a form is wrapped in
 * this panel and all rows line up. Hiding the panel hides the row without leaving a gap.
 */
public class FixedWidthPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient JComponent child;
    /** The width. */
    private final int width;

    /**
     * Creates the row.
     *
     * @param child the component in the row
     * @param width the width of the row in pixels
     */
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
