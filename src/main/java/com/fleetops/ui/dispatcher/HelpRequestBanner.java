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

/**
 * The notice at Dispatcher login: "N help requests are waiting for an answer." with "Show them" and a close
 * button (FR-82). It is loaded once, when the Dispatcher screen opens after the login; the rows stay
 * highlighted in the Incidents tab while the requests are Open.
 *
 * <p>Known simplification: every help request that is still Open counts, not only those created while no
 * Dispatcher was logged in, because no table records when the last Dispatcher logged out (see
 * {@code docs/DESIGN_CHANGES.md}).
 */
public class HelpRequestBanner extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Color BACKGROUND = new Color(0xE3, 0xEE, 0xFB);

    private final transient IncidentService incidents;
    /** Shows the text. */
    private final JLabel text = new JLabel(" ");
    /** The "Show them" button. */
    private final JButton showButton = UiKit.primary("Show them");
    /** The "×" button. */
    private final JButton closeButton = new JButton("×");

    /**
     * Creates the banner, hidden until {@link #reload()} finds a waiting request. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param showThem opens the Incidents tab with the waiting help requests
     */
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

    /** @return the notice text, for tests */
    String text() {
        return text.getText();
    }

    /** @return the Show them button, for tests */
    JButton showButton() {
        return showButton;
    }
}
