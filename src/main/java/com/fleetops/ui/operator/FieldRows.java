package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

final class FieldRows extends JPanel {

    private static final long serialVersionUID = 1L;
    private int row;

    FieldRows() {
        super(new GridBagLayout());
        setOpaque(false);
    }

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

    JPanel atTop() {
        JPanel wrapper = new JPanel(new java.awt.BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(this, java.awt.BorderLayout.NORTH);
        return wrapper;
    }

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
