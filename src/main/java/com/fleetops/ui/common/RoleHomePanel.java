package com.fleetops.ui.common;

import com.fleetops.domain.model.User;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/**
 * The first screen of a role until its real screens exist: a welcome card with the user's name and what
 * the role does (FR-02). Each role's real screen replaces it in {@code RoleViews}.
 */
public class RoleHomePanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 520;

    /**
     * Creates the welcome card.
     *
     * @param user the logged-in user
     */
    public RoleHomePanel(User user) {
        super(new GridBagLayout());
        setBackground(Theme.BACKGROUND);

        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Theme.SURFACE);
        card.setBorder(new CompoundBorder(new LineBorder(Theme.BORDER), new EmptyBorder(28, 36, 28, 36)));
        card.setPreferredSize(new Dimension(TEXT_WIDTH + 72, 230));

        JLabel heading = new JLabel(RoleLabels.consoleName(user.getRole()));
        heading.setFont(Theme.font(Font.BOLD, 22));
        heading.setForeground(Theme.PRIMARY);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(heading);
        card.add(javax.swing.Box.createVerticalStrut(10));

        JLabel welcome = new JLabel("Welcome, " + user.getFullName() + ".");
        welcome.setFont(Theme.font(Font.PLAIN, 15));
        welcome.setForeground(Theme.TEXT);
        welcome.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(welcome);
        card.add(javax.swing.Box.createVerticalStrut(10));

        WrappedLabel what = new WrappedLabel(RoleLabels.description(user.getRole()), TEXT_WIDTH);
        what.setForeground(Theme.TEXT);
        what.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(what);
        card.add(javax.swing.Box.createVerticalStrut(14));

        WrappedLabel note = new WrappedLabel("These screens are being added; this page is shown until they are ready.",
                TEXT_WIDTH);
        note.setForeground(Theme.TEXT_MUTED);
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(note);
        add(card);
    }
}
