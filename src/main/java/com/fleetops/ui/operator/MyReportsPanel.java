package com.fleetops.ui.operator;

import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.IncidentText;
import com.fleetops.ui.map.MapStyle;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * "My reports" (FR-51): the incidents and help requests of the operator's own vessel, newest first, with their
 * status and the Dispatcher's response. The list comes from {@link IncidentService#myIncidents()} and
 * {@link IncidentService#myRequests()}, which only ever return the assigned vessel's records (NFR-11). It reloads
 * when an incident or help request changes, here or in another window (FR-43), while it is on screen. Selecting a
 * row tells the chat which record it is about (FR-48).
 */
public class MyReportsPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int STATUS_COLUMN = 4;
    private static final int RESPONSE_COLUMN = 5;

    private final transient IncidentService incidents;
    private final transient Consumer<CaseRow> onSelected;
    /** The case rows shown in the table. */
    private final RowTableModel<CaseRow> model = new RowTableModel<>(List.of(
            new RowTableModel.Column<>("ID", OperatorText::reportId),
            new RowTableModel.Column<>("Type", OperatorText::type),
            new RowTableModel.Column<>("Severity", IncidentText::severity),
            new RowTableModel.Column<>("Submitted", row -> OperatorText.submitted(row.created())),
            new RowTableModel.Column<>("Status", row -> OperatorText.status(row.status())),
            new RowTableModel.Column<>("Dispatcher response", OperatorText::response)));
    /** The table. */
    private final JTable table = new JTable(model);
    /** Shows the empty. */
    private final JLabel empty = new JLabel("You have not reported anything yet.");
    /** Shows the summary. */
    private final JLabel summary = new JLabel(" ");
    /** The detail. */
    private final ReportDetailPanel detail = new ReportDetailPanel();
    private transient Consumer<List<CaseRow>> onLoaded = rows -> { };

    /**
     * Creates the panel; it loads nothing until {@link #reload()} is called, which the screen does once the
     * operator has a usable vessel (without one the services refuse, FR-85). Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param events where changes are announced; {@code null} turns the automatic reload off (tests)
     * @param onSelected called on the Swing thread with the selected report, or {@code null} when none is selected
     */
    public MyReportsPanel(IncidentService incidents, FleetEventPublisher events, Consumer<CaseRow> onSelected) {
        super(new BorderLayout(0, 6));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.onSelected = Objects.requireNonNull(onSelected, "onSelected");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        table.getColumnModel().getColumn(STATUS_COLUMN).setCellRenderer(new StatusRenderer());
        table.getColumnModel().getColumn(RESPONSE_COLUMN).setCellRenderer(new TooltipRenderer());
        int[] widths = {64, 160, 72, 104, 116, 330};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                CaseRow row = selectedRow();
                detail.show(row);
                this.onSelected.accept(row);
            }
        });
        empty.setForeground(Theme.TEXT_MUTED);
        empty.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 0));
        empty.setVisible(false);   // shown only after a load that found nothing
        summary.setForeground(Theme.TEXT_MUTED);
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.add(UiKit.heading("My reports"), BorderLayout.WEST);
        top.add(summary, BorderLayout.EAST);
        // the table on top, with its full width, and the selected report's details below; the divider can be
        // dragged or collapsed
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, true, UiKit.scroll(table), detail);
        split.setOneTouchExpandable(true);
        split.setResizeWeight(0.6);
        SplitLayout.keepShare(split, 0.6);
        split.setDividerSize(9);
        split.setBorder(null);
        split.setOpaque(false);
        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        add(empty, BorderLayout.SOUTH);
        EventReload.attach(this, events, this::reload, FleetEventType.INCIDENT_REPORTED);
    }

    /**
     * Tells someone the reports after each load, for example the tab badge that counts new answers.
     *
     * @param listener called on the Swing thread with the loaded reports
     */
    public void setOnLoaded(Consumer<List<CaseRow>> listener) {
        onLoaded = Objects.requireNonNull(listener, "listener");
    }

    /** Loads the operator's incidents and help requests in the background (FR-51). */
    public void reload() {
        UiKit.run(this, () -> merge(incidents.myIncidents(), incidents.myRequests()), rows -> {
            CaseRow keep = selectedRow();
            model.setRows(rows);
            empty.setVisible(rows.isEmpty());
            summary.setText(OperatorText.reportsSummary(rows));
            onLoaded.accept(rows);
            if (keep != null) {
                select(keep);
            }
        });
    }

    /**
     * Puts the incidents and help requests into one list, newest first.
     *
     * @param incidentList the operator's incidents
     * @param requestList the operator's help requests
     * @return the rows
     */
    static List<CaseRow> merge(List<Incident> incidentList, List<AssistanceRequest> requestList) {
        List<CaseRow> rows = new ArrayList<>();
        incidentList.forEach(i -> rows.add(CaseRow.of(i)));
        requestList.forEach(r -> rows.add(CaseRow.of(r)));
        rows.sort(Comparator.comparing(CaseRow::created, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CaseRow::id, Comparator.reverseOrder()));
        return rows;
    }

    /**
     * Returns the selected report, or {@code null}.
     *
     * @return the selected report, or {@code null}
     */
    public CaseRow selectedRow() {
        return UiKit.selected(table, model);
    }

    /**
     * Selects a report again after a reload.
     *
     * @param wanted the report to select; nothing happens if it is gone
     */
    private void select(CaseRow wanted) {
        for (int i = 0; i < model.getRowCount(); i++) {
            if (wanted.sameRecord(model.rowAt(i))) {
                int view = table.convertRowIndexToView(i);
                table.getSelectionModel().setSelectionInterval(view, view);
                return;
            }
        }
    }

    /** @return the colour of a status: Open blue, in hand orange, Resolved green */
    static Color colour(IncidentStatus status) {
        return switch (status) {
            case OPEN -> MapStyle.VESSEL_HELP;
            case ACKNOWLEDGED, IN_PROGRESS -> MapStyle.WARNING_TEXT;
            case RESOLVED -> MapStyle.VESSEL_NORMAL;
        };
    }

    /** @return the rows, for tests */
    List<CaseRow> rows() {
        return model.rows();
    }

    /** @return the table, for tests */
    JTable table() {
        return table;
    }

    /** @return the hint shown when there are no reports, for tests */
    JLabel emptyLabel() {
        return empty;
    }

    /** Draws the status with a coloured dot. */
    private final class StatusRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row,
                int column) {
            super.getTableCellRendererComponent(t, "● " + value, selected, focus, row, column);
            CaseRow shown = model.rowAt(t.convertRowIndexToModel(row));
            if (!selected && shown != null) {
                setForeground(colour(shown.status()));
            }
            return this;
        }
    }

    /** Shows the whole response as a tooltip, because the column is narrow. */
    private static final class TooltipRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row,
                int column) {
            super.getTableCellRendererComponent(t, value, selected, focus, row, column);
            setToolTipText(value == null ? null : String.valueOf(value));
            return this;
        }
    }
}
