package com.fleetops.ui.common;

import java.awt.Dimension;
import java.awt.Insets;
import javax.swing.JLabel;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/**
 * A label that wraps plain text at a fixed width and reports the height of the wrapped text, so a long
 * message is never cut off (NFR-06). A normal {@link JLabel} with HTML text reports the height of one
 * long line and wraps only when it is painted.
 */
public class WrappedLabel extends JLabel {

    private static final long serialVersionUID = 1L;

    /** The width. */
    private final int width;

    /**
     * Creates an empty label.
     *
     * @param width the width of the label in pixels, including its border
     */
    public WrappedLabel(int width) {
        this("", width);
    }

    /**
     * Creates a label with a text.
     *
     * @param text the plain text; it is shown as it is, not read as HTML
     * @param width the width of the label in pixels, including its border
     */
    public WrappedLabel(String text, int width) {
        this.width = width;
        setPlainText(text);
    }

    /**
     * Shows a plain text.
     *
     * @param text the text; it is shown as it is, not read as HTML
     */
    public final void setPlainText(String text) {
        setText(Html.body(text));
    }

    @Override
    public Dimension getPreferredSize() {
        Object view = getClientProperty(BasicHTML.propertyKey);
        if (!(view instanceof View html)) {
            return super.getPreferredSize();
        }
        Insets insets = getInsets();
        html.setSize(width - insets.left - insets.right, 0);
        int height = (int) Math.ceil(html.getPreferredSpan(View.Y_AXIS)) + insets.top + insets.bottom;
        return new Dimension(width, height);
    }
}
