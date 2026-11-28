package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.List;
import java.util.Objects;
import java.util.Vector;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The Incidents tab of the Dispatcher screen: one list of the incidents and help requests, newest first, with
 * filters for type, status, severity and vessel (FR-49; severity applies to incidents only, help requests show
 * "-"). Below the list the detail of the selected record with Respond, the four statuses and "Assign to me"
 * (FR-50, FR-52); on the right the shared map and the chat with the record's vessel (FR-48).
 *
 * <p>Help requests that no Dispatcher has answered yet (status Open) are highlighted (FR-82, simple reading).
 * Selecting a row selects its vessel on the map and centres on it. The list reloads when a record or an alert
 * changes (FR-43).
 */
public class IncidentsTab extends JPanel implements DispatcherTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 640;
    private static final String MAP_TITLE = "Live fleet map";
    /** The background of a help request that waits for an answer (FR-82). */
    static final Color WAITING = new Color(0xFF, 0xF1, 0xD6);

    private final transient IncidentService incidents;
    private final transient VesselService vessels;
    private final transient MapHost host;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The type combo box. */
    private final JComboBox<CaseFilter.TypeChoice> typeBox = new JComboBox<>(new Vector<>(CaseFilter.choices()));
    /** The status combo box. */
    private final JComboBox<Choice<IncidentStatus>> statusBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("All statuses", IncidentStatus.values())));
    /** The severity combo box. */
    private final JComboBox<Choice<IncidentSeverity>> severityBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("All severities", IncidentSeverity.values())));
    /** The vessel combo box. */
    private final JComboBox<Choice<Integer>> vesselBox = new JComboBox<>(new Vector<>(Choice.ofVessels(List.of())));
    /** The case rows shown in the table. */
    private final RowTableModel<CaseRow> model;
    /** The table. */
    private final JTable table;
    /** Shows the heading. */
    private final JLabel heading = UiKit.heading("Incidents and help requests");
    /** The detail. */
    private final IncidentDetailPanel detail;
    /** The chat panel. */
    private final ChatPanel chatPanel;
    private transient CaseRow chatRow;
    /** The split pane. */
    private final JSplitPane split;
    /** The left. */
    private final JComponent left;
    /** Whether divider placed. */
    private boolean dividerPlaced;
    /** Whether updating. */
    private boolean updating;

    /**
     * Creates the tab. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param chat the chat service
     * @param vessels the vessels for the vessel filter
     * @param host the shared map
     * @param events where the services announce changes; {@code null} for tests
     */
    public IncidentsTab(IncidentService incidents, ChatService chat, VesselService vessels, MapHost host,
            FleetEventPublisher events) {
        super(new BorderLayout());
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 6, 12, 12));

        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Record", CaseRow::label),
                new RowTableModel.Column<>("Vessel", r -> DispatcherText.vessel(r.vessel())),
                new RowTableModel.Column<>("Type", r -> MapFormat.words(r.type())),
                new RowTableModel.Column<>("Severity", IncidentText::severity),
                new RowTableModel.Column<>("Status", r -> MapFormat.words(r.status())),
                new RowTableModel.Column<>("Assignee", IncidentText::assignee),
                new RowTableModel.Column<>("Reported", r -> DispatcherText.shortTime(r.created()))));
        table = new JTable(model);
        table.setDefaultRenderer(Object.class, new WaitingRenderer());
        int[] widths = {122, 106, 84, 62, 88, 86, 108};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updating) {
                selectionChanged(true);
            }
        });
        for (JComboBox<?> box : List.of(typeBox, statusBox, severityBox, vesselBox)) {
            box.addActionListener(e -> {
                if (!updating) {
                    reload();
                }
            });
        }
        severityBox.setToolTipText("Help requests have no severity; choosing one shows incidents only");

        detail = new IncidentDetailPanel(incidents, LEFT_WIDTH - 40, this::changed, this::reload);
        chatPanel = new ChatPanel(chat, events);

        left = UiKit.column(leftColumn(), LEFT_WIDTH);
        left.setMinimumSize(new Dimension(0, 0));
        JSplitPane mapChat = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mapSlot, chatPanel);
        mapChat.setResizeWeight(0.6);
        mapChat.setOneTouchExpandable(true);
        mapChat.setBorder(null);
        mapChat.setOpaque(false);
        mapChat.setDividerSize(10);
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, mapChat);
        split.setResizeWeight(0);
        split.setOneTouchExpandable(true);
        split.setBorder(null);
        split.setOpaque(false);
        split.setDividerSize(10);
        // The map's own minimum width would otherwise push the divider to the left edge.
        mapSlot.setMinimumSize(new Dimension(200, 150));
        chatPanel.setMinimumSize(new Dimension(200, 120));
        add(split, BorderLayout.CENTER);
        EventReload.attach(this, events, this::reload, FleetEventType.INCIDENT_REPORTED, FleetEventType.ALERT_RAISED);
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
        filters.add(labelled("Status", statusBox));
        filters.add(labelled("Severity (incidents only)", severityBox));
        filters.add(labelled("Vessel", vesselBox));
        JScrollPane scroll = UiKit.scroll(table);
        scroll.setPreferredSize(new Dimension(LEFT_WIDTH, 165));
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.add(filters, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);
        listCard.add(body, BorderLayout.CENTER);
        listCard.add(UiKit.hint("Newest first. Highlighted: help requests that are waiting for an answer.",
                LEFT_WIDTH - 40), BorderLayout.SOUTH);

        JPanel detailCard = UiKit.card();
        detailCard.setLayout(new BorderLayout());
        detailCard.add(detail, BorderLayout.CENTER);

        for (JPanel card : List.of(listCard, detailCard)) {
            card.setAlignmentX(LEFT_ALIGNMENT);
        }
        column.add(listCard);
        column.add(javax.swing.Box.createVerticalStrut(12));
        column.add(detailCard);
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
                vesselBox.setModel(new DefaultComboBoxModel<>(new Vector<>(Choice.ofVessels(list))));
                vesselBox.setSelectedIndex(0);
                for (int i = 0; i < vesselBox.getItemCount(); i++) {
                    if (Objects.equals(vesselBox.getItemAt(i).value(), keep)) {
                        vesselBox.setSelectedIndex(i);
                    }
                }
            } finally {
                updating = false;
            }
        });
    }

    /** Loads the records that pass the filters in the background (FR-49). */
    public void reload() {
        CaseFilter.TypeChoice type = (CaseFilter.TypeChoice) typeBox.getSelectedItem();
        IncidentStatus status = selectedValue(statusBox);
        IncidentSeverity severity = selectedValue(severityBox);
        Integer vesselId = selectedValue(vesselBox);
        boolean wantIncidents = type.kind() != CaseRow.Kind.HELP_REQUEST;
        boolean wantRequests = type.kind() != CaseRow.Kind.INCIDENT && severity == null;
        UiKit.run(this, () -> {
            List<Incident> found = wantIncidents ? incidents.listIncidents(status, severity, vesselId) : List.of();
            List<AssistanceRequest> asked = wantRequests ? incidents.listRequests(status, vesselId) : List.of();
            return CaseFilter.merge(found, asked, type);
        }, this::showRows);
    }

    private void showRows(List<CaseRow> rows) {
        CaseRow selected = selectedRow();
        updating = true;
        try {
            model.setRows(rows);
            heading.setText("Incidents and help requests (" + rows.size() + ")");
            for (int i = 0; selected != null && i < rows.size(); i++) {
                if (rows.get(i).sameRecord(selected)) {
                    int view = table.convertRowIndexToView(i);
                    table.setRowSelectionInterval(view, view);
                    table.scrollRectToVisible(table.getCellRect(view, 0, true));
                }
            }
        } finally {
            updating = false;
        }
        selectionChanged(false);
    }

    private void selectionChanged(boolean byUser) {
        CaseRow row = selectedRow();
        detail.showRecord(row);
        if (row == null || !row.sameRecord(chatRow)) {
            chatPanel.showRecord(row);
        }
        chatRow = row;
        if (row != null && byUser) {
            host.map().selectVessel(row.vessel().getVesselId(), true);
        }
    }


    private void changed() {
        reload();
        host.map().refresh();
    }

    /** Shows the help requests that wait for an answer, for the FR-82 notice. */
    public void showWaitingHelpRequests() {
        updating = true;
        try {
            typeBox.setSelectedItem(CaseFilter.TypeChoice.ALL_HELP_REQUESTS);
            statusBox.setSelectedIndex(1 + IncidentStatus.OPEN.ordinal());
            severityBox.setSelectedIndex(0);
            vesselBox.setSelectedIndex(0);
        } finally {
            updating = false;
        }
        reload();
    }

    /** Puts the cursor in the response field of the selected record. */
    public void focusResponse() {
        detail.focusResponse();
    }

    private CaseRow selectedRow() {
        return UiKit.selected(table, model);
    }

    private static <T> T selectedValue(JComboBox<Choice<T>> box) {
        @SuppressWarnings("unchecked")
        Choice<T> choice = (Choice<T>) box.getSelectedItem();
        return choice == null ? null : choice.value();
    }

    /** @return the list, for tests */
    JTable table() {
        return table;
    }

    /** @return the Type filter, for tests */
    JComboBox<CaseFilter.TypeChoice> typeBox() {
        return typeBox;
    }

    /** @return the Status filter, for tests */
    JComboBox<Choice<IncidentStatus>> statusBox() {
        return statusBox;
    }

    /** @return the Severity filter, for tests */
    JComboBox<Choice<IncidentSeverity>> severityBox() {
        return severityBox;
    }

    /** @return the detail view, for tests */
    IncidentDetailPanel detail() {
        return detail;
    }

    /** @return the chat, for tests */
    ChatPanel chatPanel() {
        return chatPanel;
    }

    /** Highlights help requests that are waiting for an answer (FR-82). */
    private final class WaitingRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            Component c = super.getTableCellRendererComponent(t, value, selected, focus, row, column);
            CaseRow record = model.rowAt(t.convertRowIndexToModel(row));
            boolean waiting = record.waiting();
            if (!selected) {
                c.setBackground(waiting ? WAITING : t.getBackground());
                c.setForeground(Theme.TEXT);
            }
            c.setFont(c.getFont().deriveFont(waiting ? Font.BOLD : Font.PLAIN));
            setToolTipText(waiting ? "Waiting for an answer" : null);
            return c;
        }
    }
}
