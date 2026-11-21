package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.Objects;
import javax.swing.JTextField;

/**
 * A text field that shows a muted hint while it is empty and does not have the focus, for example "Type a message
 * to the Dispatcher". Display only.
 */
final class HintTextField extends JTextField {

    private static final long serialVersionUID = 1L;
    private final String hint;

    /**
     * Creates the field.
     *
     * @param hint the text shown while the field is empty
     */
    HintTextField(String hint) {
        this.hint = Objects.requireNonNull(hint, "hint");
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                repaint();
            }
        });
    }

    /** @return the hint */
    String hint() {
        return hint;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!getText().isEmpty() || isFocusOwner()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(Theme.TEXT_MUTED);
        g2.setFont(getFont());
        Insets insets = getInsets();
        int baseline = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
        g2.drawString(hint, insets.left + 2, baseline);
        g2.dispose();
    }
}
