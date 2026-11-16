package com.fleetops.ui.frame;

import com.fleetops.ui.common.LogoBadge;
import com.fleetops.ui.common.Theme;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;

/**
 * A small window shown while FleetOps connects to the database and builds itself. It tells the user
 * that something is happening, and it keeps the Swing thread alive: with no window open, Java ends the
 * program a moment after the Swing thread becomes idle.
 */
public class StartupWindow extends JWindow {

    private static final long serialVersionUID = 1L;

    /** Creates the window centred on the screen; call {@link #setVisible(boolean)} to show it. */
    public StartupWindow() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(28, 48, 28, 48)));

        LogoBadge logo = new LogoBadge(72);
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        panel.add(logo);
        panel.add(Box.createVerticalStrut(12));
        JLabel title = new JLabel("FleetOps");
        title.setFont(Theme.font(Font.BOLD, 24));
        title.setForeground(Theme.TEXT);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        panel.add(title);
        panel.add(Box.createVerticalStrut(4));
        JLabel status = new JLabel("Starting\u2026");
        status.setForeground(Theme.TEXT_MUTED);
        status.setAlignmentX(Component.CENTER_ALIGNMENT);
        panel.add(status);

        setContentPane(panel);
        pack();
        Dimension size = getSize();
        setSize(Math.max(size.width, 320), size.height);
        setLocationRelativeTo(null);
    }
}
