package com.fleetops.ui.admin;

import com.fleetops.ui.common.UiKit;
import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.service.alert.AlertService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.map.MapFormat;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * The alert rules (FR-40): for every alert type whether it is raised and its severity, and the two
 * thresholds, the approach distance to a restricted area and the waiting time before an unanswered help
 * request raises a reminder (FR-82). The allowed ranges are checked by {@link AlertService}.
 */
class AlertRulesPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The controls of one alert type. */
    private record RuleRow(JCheckBox enabled, JComboBox<AlertSeverity> severity, JTextField threshold) {
    }

    private final transient AlertService alerts;
    private final Map<AlertType, RuleRow> rows = new EnumMap<>(AlertType.class);
    private final JButton saveButton = UiKit.primary("Save alert rules");
    private final JLabel status = new JLabel(" ");
    private transient List<AlertRule> loaded = List.of();

    /**
     * Creates the panel.
     *
     * @param alerts the alert service
     */
    AlertRulesPanel(AlertService alerts) {
        super(new BorderLayout(0, 10));
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        setOpaque(false);
        add(UiKit.subheading("Alert rules"), BorderLayout.NORTH);
        add(grid(), BorderLayout.CENTER);
        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        south.setOpaque(false);
        south.add(saveButton);
        south.add(javax.swing.Box.createHorizontalStrut(10));
        status.setForeground(Theme.TEXT_MUTED);
        south.add(status);
        add(south, BorderLayout.SOUTH);
        saveButton.addActionListener(e -> save());
    }

    private JComponent grid() {
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        String[] headings = {"Alert type", "On", "Severity", "Threshold"};
        for (int col = 0; col < headings.length; col++) {
            JLabel heading = new JLabel(headings[col]);
            heading.setForeground(Theme.TEXT_MUTED);
            grid.add(heading, cell(col, 0));
        }
        int y = 1;
        for (AlertType type : AlertType.values()) {
            JCheckBox enabled = new JCheckBox();
            enabled.setOpaque(false);
            JComboBox<AlertSeverity> severity = new JComboBox<>(AlertSeverity.values());
            severity.setRenderer(new DefaultListCellRenderer() {
                private static final long serialVersionUID = 1L;

                @Override
                public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                        boolean selected, boolean focus) {
                    Object text = value instanceof AlertSeverity s ? MapFormat.words(s) : value;
                    return super.getListCellRendererComponent(list, text, index, selected, focus);
                }
            });
            String unit = unit(type);
            JTextField threshold = unit == null ? null : new JTextField(6);
            grid.add(new JLabel(MapFormat.words(type)), cell(0, y));
            grid.add(enabled, cell(1, y));
            grid.add(severity, cell(2, y));
            if (threshold == null) {
                grid.add(new JLabel("-"), cell(3, y));
            } else {
                JPanel field = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
                field.setOpaque(false);
                field.add(threshold);
                field.add(new JLabel(unit));
                grid.add(field, cell(3, y));
            }
            rows.put(type, new RuleRow(enabled, severity, threshold));
            y++;
        }
        GridBagConstraints filler = cell(4, 0);
        filler.weightx = 1;
        grid.add(new JLabel(), filler);
        return grid;
    }

    /** @return the unit of the type's threshold, or {@code null} if the type has none */
    static String unit(AlertType type) {
        return switch (type) {
            case APPROACHING_RESTRICTED_AREA -> "NM (approach distance)";
            case HELP_REQUEST_REMINDER -> "minutes (reminder time)";
            default -> null;
        };
    }

    private static GridBagConstraints cell(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(2, 0, 2, 12);
        return c;
    }

    /** Loads the rules in the background. */
    void reload() {
        UiKit.run(this, alerts::listRules, this::show);
    }

    private void show(List<AlertRule> rules) {
        loaded = rules;
        for (AlertRule rule : rules) {
            RuleRow row = rows.get(rule.getAlertType());
            row.enabled().setSelected(rule.isEnabled());
            row.severity().setSelectedItem(rule.getSeverity());
            if (row.threshold() != null) {
                row.threshold().setText(UiKit.plain(rule.getThreshold()));
            }
        }
    }

    /** One change read from the controls on the Swing thread. */
    private record Edit(AlertType type, boolean enabled, AlertSeverity severity, String threshold, AlertRule before) {
    }

    private void save() {
        List<Edit> edits = new ArrayList<>();
        for (AlertRule rule : loaded) {
            RuleRow row = rows.get(rule.getAlertType());
            edits.add(new Edit(rule.getAlertType(), row.enabled().isSelected(),
                    (AlertSeverity) row.severity().getSelectedItem(),
                    row.threshold() == null ? null : row.threshold().getText(), rule));
        }
        UiKit.run(this, () -> {
            int changed = 0;
            for (Edit edit : edits) {
                Double threshold = edit.threshold() == null ? null
                        : UiKit.optionalNumber(edit.threshold(), "The threshold of " + MapFormat.words(edit.type()));
                AlertRule before = edit.before();
                boolean same = before.isEnabled() == edit.enabled() && before.getSeverity() == edit.severity()
                        && Objects.equals(before.getThreshold(), threshold);
                if (!same) {
                    alerts.updateRule(edit.type(), edit.enabled(), edit.severity(), threshold);
                    changed++;
                }
            }
            return changed;
        }, changed -> {
            reload();
            status.setText(changed == 0 ? "Nothing was changed." : changed + (changed == 1 ? " alert rule" : " alert rules")
                    + " saved.");
        });
    }

    /** Sets the controls of one type, for tests. */
    void setRule(AlertType type, boolean enabled, AlertSeverity severity, String threshold) {
        RuleRow row = rows.get(type);
        row.enabled().setSelected(enabled);
        row.severity().setSelectedItem(severity);
        if (row.threshold() != null) {
            row.threshold().setText(threshold);
        }
    }

    /** Clicks the save button, for tests. */
    void clickSave() {
        saveButton.doClick();
    }

    /** @return the status text after saving, for tests */
    String statusText() {
        return status.getText();
    }

    /** @return whether the rules were loaded, for tests */
    boolean isLoaded() {
        return !loaded.isEmpty();
    }
}
