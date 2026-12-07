package com.fleetops.ui.dispatcher;

import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/** Login notice about help requests waiting for an answer (FR-82). */
public class HelpRequestBanner extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Color BACKGROUND = new Color(0xE3, 0xEE, 0xFB);

    private final transient IncidentService incidents;
    private final JLabel text = new JLabel(" ");
    private final JButton showButton = UiKit.primary("Show them");
    private final JButton closeButton = new JButton("×");

    /** Creates the banner, hidden until reload() finds a waiting request. */
    public HelpRequestBanner(IncidentService incidents, Runnable showThem) {
        super(new BorderLayout(12, 0));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        Objects.requireNonNull(showThem, "showThem");
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(4, 14, 4, 8)));
        text.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE));
        text.setForeground(Theme.PRIMARY);
        add(text, BorderLayout.CENTER);
        closeButton.setToolTipText("Close this notice");
        closeButton.setFocusable(false);
        closeButton.setBorderPainted(false);
        closeButton.setContentAreaFilled(false);
        closeButton.setFont(Theme.font(Font.PLAIN, 16));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(showButton);
        buttons.add(closeButton);
        add(buttons, BorderLayout.EAST);
        showButton.addActionListener(e -> {
            showThem.run();
            setVisible(false);
        });
        closeButton.addActionListener(e -> setVisible(false));
        setVisible(false);
    }

    /** Counts the waiting help requests in the background and shows the notice if there are any (FR-82). */
    public void reload() {
        UiKit.run(this, incidents::countWaitingHelpRequests, count -> {
            if (count > 0) {
                text.setText(IncidentText.waitingNotice(count));
            }
            setVisible(count > 0);
            revalidate();
        });
    }

    String text() {
        return text.getText();
    }

    JButton showButton() {
        return showButton;
    }
}
