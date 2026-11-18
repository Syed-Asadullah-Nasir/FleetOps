package com.fleetops.ui.admin;

import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.ui.common.Theme;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * The system limits: the default fuel burn rate and the minimum fuel reserve (FR-33), and the tolerance
 * within which ports and vessel positions may lie outside the navigable water (FR-14). The allowed ranges
 * are those of {@link FuelService} and {@link SettingsService}; a restored snapshot is checked against the
 * same ranges (FR-89).
 */
class SystemLimitsPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient FuelService fuel;
    private final transient SettingsService settings;
    private final JTextField burnField = new JTextField(8);
    private final JTextField reserveField = new JTextField(8);
    private final JTextField toleranceField = new JTextField(8);
    private final JButton saveButton = AdminKit.primary("Save limits");
    private final JLabel status = new JLabel(" ");
    private transient Limits loaded;

    /** The values shown, as loaded. */
    private record Limits(double burn, double reserve, double tolerance) {
    }

    /**
     * Creates the panel.
     *
     * @param fuel the fuel settings
     * @param settings the position tolerance
     */
    SystemLimitsPanel(FuelService fuel, SettingsService settings) {
        super(new BorderLayout(0, 10));
        this.fuel = Objects.requireNonNull(fuel, "fuel");
        this.settings = Objects.requireNonNull(settings, "settings");
        setOpaque(false);
        add(AdminKit.subheading("Fuel and position limits"), BorderLayout.NORTH);
        AdminKit.Form form = new AdminKit.Form()
                .add("Default burn rate (t/NM)", burnField)
                .add("Minimum fuel reserve (t)", reserveField)
                .add("Position tolerance (NM)", toleranceField);
        form.wide(AdminKit.hint("A vessel without its own burn rate uses the default burn rate. The tolerance is how "
                + "far a port or vessel may lie outside the navigable water and still count as inside.",
                AdminKit.TEXT_WIDTH));
        add(form, BorderLayout.CENTER);
        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        south.setOpaque(false);
        south.add(saveButton);
        south.add(Box.createHorizontalStrut(10));
        status.setForeground(Theme.TEXT_MUTED);
        south.add(status);
        add(south, BorderLayout.SOUTH);
        saveButton.addActionListener(e -> save());
    }

    /** Never taller than needed, so the snapshot panel below starts right after it. */
    @Override
    public java.awt.Dimension getMaximumSize() {
        return new java.awt.Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    /** Loads the current values in the background. */
    void reload() {
        AdminKit.run(this, () -> {
            String tolerance = settings.getSetting(PositionCheck.TOLERANCE_KEY);
            return new Limits(fuel.defaultBurnPerNm(), fuel.minimumReserveT(),
                    tolerance == null ? PositionCheck.DEFAULT_TOLERANCE_NM : Double.parseDouble(tolerance.trim()));
        }, limits -> {
            loaded = limits;
            burnField.setText(AdminKit.plain(limits.burn()));
            reserveField.setText(AdminKit.plain(limits.reserve()));
            toleranceField.setText(AdminKit.plain(limits.tolerance()));
        });
    }

    private void save() {
        Limits before = loaded;
        if (before == null) {
            return;
        }
        String burn = burnField.getText();
        String reserve = reserveField.getText();
        String tolerance = toleranceField.getText();
        status.setText(" ");
        // After success, or after an error that stopped part-way, show what is stored now.
        AdminKit.run(this, () -> {
            double b = AdminKit.number(burn, "The default burn rate");
            double r = AdminKit.number(reserve, "The minimum fuel reserve");
            double t = AdminKit.number(tolerance, "The position tolerance");
            int changed = 0;
            if (b != before.burn()) {
                fuel.setDefaultBurnPerNm(b);
                changed++;
            }
            if (r != before.reserve()) {
                fuel.setMinimumReserveT(r);
                changed++;
            }
            if (t != before.tolerance()) {
                settings.setPositionToleranceNm(t);
                changed++;
            }
            return changed;
        }, changed -> status.setText(changed == 0 ? "Nothing was changed." : "Saved."), this::reload);
    }

    /** Fills the fields, for tests. */
    void fill(String burn, String reserve, String tolerance) {
        burnField.setText(burn);
        reserveField.setText(reserve);
        toleranceField.setText(tolerance);
    }

    /** Clicks the save button, for tests. */
    void clickSave() {
        saveButton.doClick();
    }

    /** @return whether the values were loaded, for tests */
    boolean isLoaded() {
        return loaded != null;
    }

    /** @return the status text, for tests */
    String statusText() {
        return status.getText();
    }
}
