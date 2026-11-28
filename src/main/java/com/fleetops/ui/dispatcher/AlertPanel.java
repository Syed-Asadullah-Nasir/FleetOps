package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.Alert;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.Objects;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The Alerts tab of the Dispatcher screen. It lists the active alerts, most severe and newest first (FR-41),
 * filtered by type, severity, vessel and status; the status "Resolved" shows the history, including the alerts
 * the system resolved itself with the note "auto-resolved" (FR-81). The Dispatcher acknowledges or resolves the
 * selected alert with an optional comment; the service records who did it and when (FR-42). A copy that someone
 * else changed meanwhile is refused with "This alert was changed by someone else. Please reload." and the list
 * is reloaded (FR-83). New alerts appear without reloading (FR-43).
 *
 * <p>Selecting an alert selects its vessel on the shared map and centres on it, also when its voyage has no
 * route. The Phase 1 method {@code onEvent} is realised by {@link EventReload}.
 */
public class AlertPanel extends JPanel implements DispatcherTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 600;
    private static final String MAP_TITLE = "Live fleet map";

    /** The status entries: Active (open and acknowledged) is the default, Resolved shows the history. */
    static final List<Choice<AlertStatus>> STATUSES = List.of(new Choice<>("Active (open and acknowledged)", null),
            new Choice<>("Open", AlertStatus.OPEN), new Choice<>("Acknowledged", AlertStatus.ACKNOWLEDGED),
            new Choice<>("Resolved (history)", AlertStatus.RESOLVED));

    private final transient AlertService alerts;
    private final transient VesselService vessels;
    private final transient MapHost host;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The type combo box. */
    private final JComboBox<Choice<AlertType>> typeBox =
            new JComboBox<>(vector(Choice.ofEnum("All types", AlertType.values())));
    /** The severity combo box. */
    private final JComboBox<Choice<AlertSeverity>> severityBox =
            new JComboBox<>(vector(Choice.ofEnum("All severities", AlertSeverity.values())));
    /** The vessel combo box. */
    private final JComboBox<Choice<Integer>> vesselBox = new JComboBox<>(vector(Choice.ofVessels(List.of())));
    /** The status combo box. */
    private final JComboBox<Choice<AlertStatus>> statusBox = new JComboBox<>(vector(STATUSES));
    /** The alerts shown in the table. */
    private final RowTableModel<Alert> model;
    /** The alert table. */
    private final JTable alertTable;
    /** Shows the heading. */
    private final JLabel heading = UiKit.heading("Alerts");
    /** Shows the detail. */
    private final WrappedLabel detail = new WrappedLabel("Select an alert to see it here.", LEFT_WIDTH - 40);
    /** The comment text field. */
    private final JTextField commentField = new JTextField();
    /** The "Acknowledge" button. */
    private final JButton acknowledgeButton = UiKit.primary("Acknowledge");
    /** The "Resolve" button. */
    private final JButton resolveButton = UiKit.secondary("Resolve");
    /** The split pane. */
    private final JSplitPane split;
    /** The left. */
    private final JComponent left;
    /** Whether divider placed. */
    private boolean dividerPlaced;
    /** Whether updating. */
    private boolean updating;
    /** Whether busy. */
    private boolean busy;

    /**
     * Creates the tab. Called on the Swing thread.
     *
     * @param alerts the alert service
     * @param vessels the vessels for the vessel filter
     * @param host the shared map
     * @param events where the services announce alerts; {@code null} for tests
     */
    public AlertPanel(AlertService alerts, VesselService vessels, MapHost host, FleetEventPublisher events) {
        super(new BorderLayout());
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 6, 12, 12));

        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Severity", a -> DispatcherText.severity(a.getSeverity())),
                new RowTableModel.Column<>("Alert", DispatcherText::alertHeadline),
                new RowTableModel.Column<>("Status", a -> MapFormat.words(a.getStatus())),
                new RowTableModel.Column<>("Created", a -> DispatcherText.shortTime(a.getCreatedAt())),
                new RowTableModel.Column<>("Handled by", IncidentText::handledBy),
                new RowTableModel.Column<>("Note", IncidentText::note)));
        alertTable = new JTable(model);
        alertTable.getColumnModel().getColumn(0).setCellRenderer(new SeverityRenderer());
        int[] widths = {75, 230, 90, 95, 110, 160};
        for (int i = 0; i < widths.length; i++) {
            alertTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        alertTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        alertTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updating) {
                selectionChanged();
            }
        });
        for (JComboBox<?> box : List.of(typeBox, severityBox, vesselBox, statusBox)) {
            box.addActionListener(e -> {
                if (!updating) {
                    reload();
                }
            });
        }
        acknowledgeButton.addActionListener(e -> onAcknowledge());
        resolveButton.addActionListener(e -> onResolve());
        commentField.setToolTipText("Optional comment, kept with the alert");

        left = UiKit.column(leftColumn(), LEFT_WIDTH);
        left.setMinimumSize(new Dimension(0, 0));
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, mapSlot);
        split.setResizeWeight(0);
        split.setOneTouchExpandable(true);
        split.setBorder(null);
        split.setOpaque(false);
        split.setDividerSize(10);
        // The map's own minimum width would otherwise push the divider to the left edge.
        mapSlot.setMinimumSize(new Dimension(200, 150));
        add(split, BorderLayout.CENTER);
        updateButtons();
        EventReload.attach(this, events, this::reload, FleetEventType.ALERT_RAISED);
    }

    private static <T> java.util.Vector<T> vector(List<T> items) {
        return new java.util.Vector<>(items);
    }

    private JComponent leftColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);

        JPanel listCard = UiKit.card();
        listCard.setLayout(new BorderLayout(0, 8));
        listCard.add(heading, BorderLayout.NORTH);
        JPanel filters = new JPanel(new GridLayout(2, 2, 8, 6));
        filters.setOpaque(false);
        filters.add(labelled("Type", typeBox));
        filters.add(labelled("Severity", severityBox));
        filters.add(labelled("Vessel", vesselBox));
        filters.add(labelled("Status", statusBox));
        JScrollPane scroll = UiKit.scroll(alertTable);
        scroll.setPreferredSize(new Dimension(LEFT_WIDTH, 190));
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.add(filters, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);
        listCard.add(body, BorderLayout.CENTER);
        listCard.add(UiKit.hint("Most severe first, then newest. \"Resolved (history)\" also shows the alerts the "
                + "system resolved itself (auto-resolved).", LEFT_WIDTH - 40), BorderLayout.SOUTH);

        JPanel actionCard = UiKit.card();
        actionCard.setLayout(new BorderLayout(0, 8));
        actionCard.add(UiKit.subheading("Selected alert"), BorderLayout.NORTH);
        JPanel actionBody = new JPanel(new BorderLayout(0, 8));
        actionBody.setOpaque(false);
        actionBody.add(detail, BorderLayout.NORTH);
        JPanel comment = new JPanel(new BorderLayout());
        comment.setOpaque(false);
        comment.add(labelled("Comment (optional)", commentField), BorderLayout.NORTH);
        actionBody.add(comment, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(acknowledgeButton);
        buttons.add(javax.swing.Box.createHorizontalStrut(8));
        buttons.add(resolveButton);
        actionBody.add(buttons, BorderLayout.SOUTH);
        actionCard.add(actionBody, BorderLayout.CENTER);

        for (JPanel card : List.of(listCard, actionCard)) {
            card.setAlignmentX(LEFT_ALIGNMENT);
        }
        column.add(listCard);
        column.add(javax.swing.Box.createVerticalStrut(12));
        column.add(actionCard);
        return column;
    }

    private static JPanel labelled(String label, JComponent field) {
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.setOpaque(false);
        JLabel text = new JLabel(label);
        text.setForeground(Theme.TEXT_MUTED);
        text.setLabelFor(field);
        panel.add(text, BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        return panel;
    }

    @Override
    public void shown() {
        if (!dividerPlaced) {
            dividerPlaced = true;
            split.setDividerLocation(left.getPreferredSize().width);
        }
        host.showIn(mapSlot, this);
        host.map().setTitle(MAP_TITLE);
        loadVessels();
        reload();
    }

    private void loadVessels() {
        UiKit.run(this, () -> vessels.searchVessels(null, null, null), list -> {
            Integer keep = selectedValue(vesselBox);
            updating = true;
            try {
                vesselBox.setModel(new javax.swing.DefaultComboBoxModel<>(vector(Choice.ofVessels(list))));
                selectValue(vesselBox, keep);
            } finally {
                updating = false;
            }
        });
    }

    /** Loads the alerts that pass the filters in the background (FR-41, FR-43). */
    public void reload() {
        AlertType type = selectedValue(typeBox);
        AlertSeverity severity = selectedValue(severityBox);
        Integer vesselId = selectedValue(vesselBox);
        AlertStatus status = selectedValue(statusBox);
        UiKit.run(this, () -> alerts.listAlerts(type, severity, vesselId, status), this::showAlerts);
    }

    private void showAlerts(List<Alert> list) {
        Alert selected = selectedAlert();
        updating = true;
        try {
            model.setRows(list);
            heading.setText("Alerts (" + list.size() + ")");
            if (selected != null) {
                selectRow(selected.getAlertId());
            }
        } finally {
            updating = false;
        }
        showDetail(selectedAlert());
    }

    private void selectRow(int alertId) {
        List<Alert> rows = model.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).getAlertId() == alertId) {
                int view = alertTable.convertRowIndexToView(i);
                alertTable.setRowSelectionInterval(view, view);
                alertTable.scrollRectToVisible(alertTable.getCellRect(view, 0, true));
                return;
            }
        }
    }

    private void selectionChanged() {
        Alert alert = selectedAlert();
        showDetail(alert);
        if (alert != null && alert.getVessel() != null) {
            host.map().selectVessel(alert.getVessel().getVesselId(), true);
        }
    }

    private void showDetail(Alert alert) {
        if (alert == null) {
            detail.setPlainText("Select an alert to see it here.");
        } else {
            StringBuilder text = new StringBuilder(alert.getMessage())
                    .append("\nCreated ").append(DispatcherText.dateTime(alert.getCreatedAt()))
                    .append(" · ").append(MapFormat.words(alert.getStatus()));
            if (alert.getHandledAt() != null) {
                text.append(" by ").append(IncidentText.handledBy(alert)).append(", ")
                        .append(DispatcherText.dateTime(alert.getHandledAt()));
            }
            if (!IncidentText.note(alert).isEmpty()) {
                text.append("\nNote: ").append(IncidentText.note(alert));
            }
            detail.setPlainText(text.toString());
        }
        updateButtons();
    }

    private void updateButtons() {
        Alert alert = selectedAlert();
        acknowledgeButton.setEnabled(!busy && CaseActions.canAcknowledge(alert));
        resolveButton.setEnabled(!busy && CaseActions.canResolve(alert));
        commentField.setEnabled(!busy && CaseActions.canResolve(alert));
    }

    /** Acknowledges the selected alert with the optional comment (FR-42). */
    public void onAcknowledge() {
        act(alert -> alerts.acknowledge(alert.getAlertId(), alert.getVersion(), commentField.getText()));
    }

    /** Resolves the selected alert with the optional comment (FR-42). */
    public void onResolve() {
        act(alert -> alerts.resolve(alert.getAlertId(), alert.getVersion(), commentField.getText()));
    }

    private void act(java.util.function.Consumer<Alert> call) {
        Alert alert = selectedAlert();
        if (alert == null || busy) {
            return;
        }
        busy = true;
        updateButtons();
        RecordAction.run(this, "alert", () -> call.accept(alert), () -> {
            commentField.setText("");
            reload();
            host.map().refresh();
        }, this::reload, () -> {
            busy = false;
            updateButtons();
        });
    }

    private Alert selectedAlert() {
        return UiKit.selected(alertTable, model);
    }

    private static <T> T selectedValue(JComboBox<Choice<T>> box) {
        Object item = box.getSelectedItem();
        @SuppressWarnings("unchecked")
        Choice<T> choice = (Choice<T>) item;
        return choice == null ? null : choice.value();
    }

    private static <T> void selectValue(JComboBox<Choice<T>> box, T value) {
        for (int i = 0; i < box.getItemCount(); i++) {
            if (Objects.equals(box.getItemAt(i).value(), value)) {
                box.setSelectedIndex(i);
                return;
            }
        }
        box.setSelectedIndex(0);
    }

    /** @return the alert table, for tests */
    JTable alertTable() {
        return alertTable;
    }

    /** @return the status filter, for tests */
    JComboBox<Choice<AlertStatus>> statusBox() {
        return statusBox;
    }

    /** @return the type filter, for tests */
    JComboBox<Choice<AlertType>> typeBox() {
        return typeBox;
    }

    /** @return the comment field, for tests */
    JTextField commentField() {
        return commentField;
    }

    /** @return the Acknowledge button, for tests */
    JButton acknowledgeButton() {
        return acknowledgeButton;
    }

    /** @return the Resolve button, for tests */
    JButton resolveButton() {
        return resolveButton;
    }

    /** Colours the severity as on the dashboard. */
    private static final class SeverityRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            if (!selected) {
                c.setForeground(switch (String.valueOf(value)) {
                    case "CRITICAL" -> Theme.ERROR;
                    case "WARNING" -> new Color(0xB2, 0x5E, 0x09);
                    default -> Theme.PRIMARY;
                });
            }
            return c;
        }
    }
}
