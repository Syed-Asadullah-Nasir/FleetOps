package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * A compact form: each row holds one or more label and field pairs side by side, so short fields (speed, fuel,
 * severity) share a line and the actions card stays low. The last field of a row takes the rest of the width.
 * Layout only.
 */
final class FieldRows extends JPanel {

    private static final long serialVersionUID = 1L;
    private int row;

    /** Creates an empty form. */
    FieldRows() {
        super(new GridBagLayout());
        setOpaque(false);
    }

    /**
     * Adds a row of label and field pairs.
     *
     * @param labelsAndFields a label text, then its field, as many times as needed
     * @return this form
     */
    FieldRows row(Object... labelsAndFields) {
        if (labelsAndFields.length == 0 || labelsAndFields.length % 2 != 0) {
            throw new IllegalArgumentException("Give a label and a field for each pair");
        }
        for (int i = 0; i < labelsAndFields.length; i += 2) {
            boolean last = i == labelsAndFields.length - 2;
            JLabel label = new JLabel((String) labelsAndFields[i]);
            label.setForeground(Theme.TEXT_MUTED);
            JComponent field = (JComponent) labelsAndFields[i + 1];
            label.setLabelFor(field);
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = row;
            c.gridx = i;
            c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(4, i == 0 ? 0 : 12, 4, 8);
            add(label, c);
            c = new GridBagConstraints();
            c.gridy = row;
            c.gridx = i + 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.gridwidth = last ? GridBagConstraints.REMAINDER : 1;
            c.insets = new Insets(4, 0, 4, 0);
            add(field, c);
        }
        row++;
        return this;
    }

    /**
     * Wraps the form so it stays at the top of the space it gets instead of floating in the middle.
     *
     * @return the wrapper to add to the card
     */
    JPanel atTop() {
        JPanel wrapper = new JPanel(new java.awt.BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(this, java.awt.BorderLayout.NORTH);
        return wrapper;
    }

    /**
     * Adds a component across the whole width, for example a hint.
     *
     * @param component the component
     * @return this form
     */
    FieldRows wide(JComponent component) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row++;
        c.gridx = 0;
        c.gridwidth = GridBagConstraints.REMAINDER;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 0, 2, 0);
        add(component, c);
        return this;
    }
}
