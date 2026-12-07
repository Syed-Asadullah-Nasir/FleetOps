package com.fleetops.ui.admin;

import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

class SystemLimitsPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient FuelService fuel;
    private final transient SettingsService settings;
    private final JTextField burnField = new JTextField(8);
    private final JTextField reserveField = new JTextField(8);
    private final JTextField toleranceField = new JTextField(8);
    private final JButton saveButton = UiKit.primary("Save limits");
    private final JLabel status = new JLabel(" ");
    private transient Limits loaded;

    private record Limits(double burn, double reserve, double tolerance) {
    }

    SystemLimitsPanel(FuelService fuel, SettingsService settings) {
        super(new BorderLayout(0, 10));
        this.fuel = Objects.requireNonNull(fuel, "fuel");
        this.settings = Objects.requireNonNull(settings, "settings");
        setOpaque(false);
        add(UiKit.subheading("Fuel and position limits"), BorderLayout.NORTH);
        UiKit.Form form = new UiKit.Form()
                .add("Default burn rate (t/NM)", burnField)
                .add("Minimum fuel reserve (t)", reserveField)
                .add("Position tolerance (NM)", toleranceField);
        form.wide(UiKit.hint("A vessel without its own burn rate uses the default burn rate. The tolerance is how "
                + "far a port or vessel may lie outside the navigable water and still count as inside.",
                UiKit.TEXT_WIDTH));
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

    @Override
    public java.awt.Dimension getMaximumSize() {
        return new java.awt.Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    void reload() {
        UiKit.run(this, () -> {
            String tolerance = settings.getSetting(PositionCheck.TOLERANCE_KEY);
            return new Limits(fuel.defaultBurnPerNm(), fuel.minimumReserveT(),
                    tolerance == null ? PositionCheck.DEFAULT_TOLERANCE_NM : Double.parseDouble(tolerance.trim()));
        }, limits -> {
            loaded = limits;
            burnField.setText(UiKit.plain(limits.burn()));
            reserveField.setText(UiKit.plain(limits.reserve()));
            toleranceField.setText(UiKit.plain(limits.tolerance()));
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
        UiKit.run(this, () -> {
            double b = UiKit.number(burn, "The default burn rate");
            double r = UiKit.number(reserve, "The minimum fuel reserve");
            double t = UiKit.number(tolerance, "The position tolerance");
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

    void fill(String burn, String reserve, String tolerance) {
        burnField.setText(burn);
        reserveField.setText(reserve);
        toleranceField.setText(tolerance);
    }

    void clickSave() {
        saveButton.doClick();
    }

    boolean isLoaded() {
        return loaded != null;
    }

    String statusText() {
        return status.getText();
    }
}
