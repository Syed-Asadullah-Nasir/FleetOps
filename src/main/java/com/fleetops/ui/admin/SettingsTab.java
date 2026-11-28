package com.fleetops.ui.admin;

import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.border.EmptyBorder;

/**
 * The Settings tab: the alert rules (FR-40, FR-82) on the left; the fuel settings and position tolerance
 * (FR-14, FR-33) and the settings snapshots (FR-63 to FR-65, FR-89) on the right. After a snapshot is
 * restored, the rules and limits are loaded again so the tab shows what is now in force.
 */
public class SettingsTab extends JPanel implements AdminTab {

    private static final long serialVersionUID = 1L;

    /** The rules. */
    private final AlertRulesPanel rules;
    /** The limits. */
    private final SystemLimitsPanel limits;
    /** The snapshots. */
    private final SnapshotsPanel snapshots;

    /**
     * Creates the tab.
     *
     * @param alerts the alert rules
     * @param fuel the fuel settings
     * @param settings the position tolerance and the snapshots
     */
    public SettingsTab(AlertService alerts, FuelService fuel, SettingsService settings) {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);
        rules = new AlertRulesPanel(alerts);
        limits = new SystemLimitsPanel(fuel, settings);
        snapshots = new SnapshotsPanel(settings, this::reloadValues);

        JPanel left = UiKit.card();
        left.setLayout(new BorderLayout());
        left.add(rules, BorderLayout.NORTH);
        JPanel right = UiKit.card();
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        limits.setAlignmentX(LEFT_ALIGNMENT);
        snapshots.setAlignmentX(LEFT_ALIGNMENT);
        right.add(limits);
        right.add(Box.createVerticalStrut(18));
        right.add(snapshots);

        JPanel columns = new JPanel(new GridLayout(1, 2, 12, 0));
        columns.setOpaque(false);
        columns.setBorder(new EmptyBorder(12, 12, 12, 12));
        columns.add(left);
        columns.add(right);
        JScrollPane scroll = new JScrollPane(columns);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getViewport().setBackground(Theme.BACKGROUND);
        add(scroll, BorderLayout.CENTER);
    }

    @Override
    public void shown() {
        reloadValues();
        snapshots.reload();
    }

    private void reloadValues() {
        rules.reload();
        limits.reload();
    }

    /** Saves a settings snapshot with the name in the snapshot panel (FR-63). */
    public void saveSnapshot() {
        snapshots.saveSnapshot();
    }
}
