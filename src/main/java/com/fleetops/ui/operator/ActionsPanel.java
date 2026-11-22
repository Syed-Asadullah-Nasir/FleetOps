package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.KeyEvent;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

/**
 * The Operator's actions in one card with three tabs, so they take the room of one form and leave the rest of the
 * screen to the map, the reports and the chat: <b>Update progress</b> (FR-58), <b>Report incident</b> (FR-45) and
 * <b>Request assistance</b> (FR-46, in red). Each tab has a mnemonic (Alt+U, Alt+R, Alt+A), so every action is two
 * clicks or one key away (NFR-05). It holds no logic.
 */
public class ActionsPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The tab titles. */
    static final String PROGRESS = "Update progress";
    static final String INCIDENT = "Report incident";
    static final String REQUEST = "Request assistance";

    /**
     * The tabs, as tall as the open form: a plain tabbed pane is as tall as its tallest form, which left a large
     * empty area under the short ones; this one gives the room to whatever is below the card (the chat).
     */
    private final JTabbedPane tabs = new JTabbedPane() {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            Dimension all = super.getPreferredSize();
            java.awt.Component selected = getSelectedComponent();
            if (selected == null) {
                return all;
            }
            int tallest = 0;
            for (int i = 0; i < getTabCount(); i++) {
                tallest = Math.max(tallest, getComponentAt(i).getPreferredSize().height);
            }
            return new Dimension(all.width, all.height - tallest + selected.getPreferredSize().height);
        }
    };

    /**
     * Creates the card. Called on the Swing thread.
     *
     * @param progress the progress form
     * @param incident the incident form
     * @param request the help request form
     * @param onRequestShown called when the Request assistance tab is opened, so the screen can load the incidents
     *        that can be linked
     */
    public ActionsPanel(ProgressPanel progress, IncidentForm incident, AssistanceForm request, Runnable onRequestShown) {
        super(new BorderLayout());
        Objects.requireNonNull(onRequestShown, "onRequestShown");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        progress.embed();
        incident.embed();
        request.embed();
        tabs.setFont(Theme.font(Font.BOLD, 14));
        tabs.addTab(PROGRESS, progress);
        tabs.addTab(INCIDENT, incident);
        tabs.addTab(REQUEST, request);
        tabs.setMnemonicAt(0, KeyEvent.VK_U);
        tabs.setMnemonicAt(1, KeyEvent.VK_R);
        tabs.setMnemonicAt(2, KeyEvent.VK_A);
        tabs.setForegroundAt(2, Theme.ERROR);
        // some looks ignore the tab foreground, so the help tab gets its own red label (with the Alt+A underline)
        javax.swing.JLabel helpTab = new javax.swing.JLabel(REQUEST);
        helpTab.setForeground(Theme.ERROR);
        helpTab.setFont(Theme.font(Font.BOLD, 14));
        helpTab.setDisplayedMnemonicIndex(REQUEST.indexOf('a'));
        tabs.setTabComponentAt(2, helpTab);
        tabs.setToolTipTextAt(0, "Position, speed, remaining fuel and voyage status (Alt+U)");
        tabs.setToolTipTextAt(1, "Tell the Dispatchers about an incident on board (Alt+R)");
        tabs.setToolTipTextAt(2, "Ask the Dispatchers for help: towing, medical, fuel, escort (Alt+A)");
        tabs.addChangeListener(e -> revalidate());
        tabs.addChangeListener(e -> {
            if (REQUEST.equals(selectedTitle())) {
                onRequestShown.run();
            }
        });
        add(tabs, BorderLayout.CENTER);
        setMinimumSize(new Dimension(240, 60));
    }

    /**
     * Opens a tab by its title.
     *
     * @param title for example {@value #REQUEST}
     */
    public void showTab(String title) {
        int index = tabs.indexOfTab(title);
        if (index >= 0) {
            tabs.setSelectedIndex(index);
        }
    }

    /** @return the title of the open tab */
    String selectedTitle() {
        int index = tabs.getSelectedIndex();
        return index < 0 ? null : tabs.getTitleAt(index);
    }

    /** @return the tabs, for tests */
    JTabbedPane tabs() {
        return tabs;
    }
}
