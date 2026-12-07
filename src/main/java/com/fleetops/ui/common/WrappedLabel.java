package com.fleetops.ui.common;

import java.awt.Dimension;
import java.awt.Insets;
import javax.swing.JLabel;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/** A label that wraps text at a fixed width (NFR-06). */
public class WrappedLabel extends JLabel {

    private static final long serialVersionUID = 1L;

    private final int width;

    /** Creates an empty label. */
    public WrappedLabel(int width) {
        this("", width);
    }

    /** Creates a label with a text. */
    public WrappedLabel(String text, int width) {
        this.width = width;
        setPlainText(text);
    }

    /** Shows a plain text. */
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
