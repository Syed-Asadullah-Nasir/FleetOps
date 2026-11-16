package com.fleetops.ui.common;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import javax.swing.JComponent;

/**
 * The FleetOps logo: an anchor inside a ring, drawn with Java2D so that no image file is needed.
 */
public class LogoBadge extends JComponent {

    private static final long serialVersionUID = 1L;

    /**
     * Creates a badge of the given size.
     *
     * @param size width and height in pixels
     */
    public LogoBadge(int size) {
        Dimension dimension = new Dimension(size, size);
        setPreferredSize(dimension);
        setMinimumSize(dimension);
        setMaximumSize(dimension);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double s = Math.min(getWidth(), getHeight());
            g.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
            g.setColor(Theme.PRIMARY);
            g.setStroke(new BasicStroke((float) (s * 0.04), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double ring = s * 0.04;
            g.draw(new Ellipse2D.Double(ring, ring, s - 2 * ring, s - 2 * ring));

            g.setStroke(new BasicStroke((float) (s * 0.055), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double cx = s / 2;
            g.draw(new Ellipse2D.Double(cx - s * 0.06, s * 0.20, s * 0.12, s * 0.12));
            g.draw(new Line2D.Double(cx, s * 0.32, cx, s * 0.74));
            g.draw(new Line2D.Double(cx - s * 0.13, s * 0.42, cx + s * 0.13, s * 0.42));
            g.draw(new Arc2D.Double(cx - s * 0.27, s * 0.40, s * 0.54, s * 0.40, 200, 140, Arc2D.OPEN));
        } finally {
            g.dispose();
        }
    }
}
