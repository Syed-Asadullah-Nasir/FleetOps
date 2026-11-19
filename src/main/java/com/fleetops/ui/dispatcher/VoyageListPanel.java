package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The list of voyages in the Voyages tab (FR-31): each voyage with vessel, origin, destination, status,
 * distance, arrival and fuel check. The filter shows the active voyages, the voyages that are held or have no
 * route (from {@link VoyageService#voyagesToRecheck()}, FR-73) or every voyage. The list reloads in the
 * background when a voyage or a restricted area changes, and keeps the selected voyage selected.
 */
public class VoyageListPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The filter choices. */
    static final String ACTIVE = "Active voyages";
    static final String RECHECK = "Held or without a route";
    static final String ALL = "All voyages";

    private final transient VoyageService voyages;
    private final transient Consumer<Voyage> onSelect;
    private final transient IntFunction<MapSnapshot.VesselMark> markOf;
    private final JComboBox<String> filter = new JComboBox<>(new String[] {ACTIVE, RECHECK, ALL});
    private final RowTableModel<Voyage> model;
    private final JTable table;
    private final JLabel count = new JLabel(" ");
    private Integer selectedId;
    private Integer pendingVesselId;
    private int lastRequest;
    private boolean reloading;

    /**
     * Creates the list. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param events where the services announce changes; {@code null} for tests
     * @param onSelect receives the selected voyage, or {@code null} when nothing is selected
     */
    public VoyageListPanel(VoyageService voyages, FleetEventPublisher events, Consumer<Voyage> onSelect) {
        this(voyages, events, onSelect, vesselId -> null);
    }

    /**
     * Creates the list with what the map knows about each vessel, so a vessel at its destination or waiting
     * at a port is described as such. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param events where the services announce changes; {@code null} for tests
     * @param onSelect receives the selected voyage, or {@code null} when nothing is selected
     * @param markOf the vessel on the map by vessel id, or {@code null} if the map does not show it
     */
    public VoyageListPanel(VoyageService voyages, FleetEventPublisher events, Consumer<Voyage> onSelect,
            IntFunction<MapSnapshot.VesselMark> markOf) {
        super(new BorderLayout(0, 8));
        this.markOf = Objects.requireNonNull(markOf, "markOf");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.onSelect = Objects.requireNonNull(onSelect, "onSelect");
        setOpaque(false);
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("ID", v -> "V-" + v.getVoyageId()),
                new RowTableModel.Column<>("Vessel", v -> DispatcherText.vessel(v.getVessel())),
                new RowTableModel.Column<>("From", DispatcherText::origin),
                new RowTableModel.Column<>("To", v -> v.getDestination() == null ? "-" : v.getDestination().getName()),
                new RowTableModel.Column<>("Status", v -> DispatcherText.status(v, mark(v))),
                new RowTableModel.Column<>("Distance", DispatcherText::distance),
                new RowTableModel.Column<>("ETA", DispatcherText::eta),
                new RowTableModel.Column<>("Fuel check", DispatcherText::fuelCheck)));
        table = new JTable(model);
        int[] widths = {45, 120, 110, 90, 150, 70, 130, 210};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(4).setCellRenderer(new StatusRenderer());
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !reloading) {
                Voyage voyage = selected();
                selectedId = voyage == null ? null : voyage.getVoyageId();
                onSelect.accept(voyage);
            }
        });

        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        header.add(UiKit.heading("Voyages"), BorderLayout.WEST);
        JPanel right = new JPanel(new BorderLayout(8, 0));
        right.setOpaque(false);
        count.setForeground(Theme.TEXT_MUTED);
        right.add(count, BorderLayout.WEST);
        right.add(filter, BorderLayout.EAST);
        header.add(right, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        javax.swing.JScrollPane scroll = UiKit.scroll(table);
        scroll.setPreferredSize(new Dimension(600, 180));
        add(scroll, BorderLayout.CENTER);
        filter.addActionListener(e -> reload());
        EventReload.attach(this, events, this::reload, FleetEventType.VOYAGE_CHANGED, FleetEventType.ZONE_CHANGED);
    }

    /** Loads the voyages of the chosen filter in the background and keeps the selection. */
    public void reload() {
        String choice = (String) filter.getSelectedItem();
        int request = ++lastRequest;
        UiKit.run(this, () -> switch (choice) {
            case RECHECK -> voyages.voyagesToRecheck();
            case ALL -> voyages.listVoyages();
            default -> voyages.listVoyages().stream().filter(v -> !DispatcherText.finished(v)).toList();
        }, list -> {
            // Loads can overlap (a tab switch and a filter change); only the newest one is shown.
            if (request == lastRequest) {
                show(list);
            }
        });
    }

    private void show(List<Voyage> list) {
        reloading = true;
        try {
            model.setRows(list);
            if (pendingVesselId != null) {
                int vesselId = pendingVesselId;
                pendingVesselId = null;
                selectedId = list.stream()
                        .filter(v -> v.getVessel().getVesselId() == vesselId && !DispatcherText.finished(v))
                        .map(Voyage::getVoyageId)
                        .max(Integer::compare)
                        .orElse(null);
            }
            count.setText(list.size() == 1 ? "1 voyage" : list.size() + " voyages");
            selectRow(selectedId);
        } finally {
            reloading = false;
        }
        onSelect.accept(selected());
    }

    private void selectRow(Integer voyageId) {
        table.clearSelection();
        if (voyageId == null) {
            return;
        }
        List<Voyage> rows = model.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).getVoyageId() == voyageId) {
                int view = table.convertRowIndexToView(i);
                table.setRowSelectionInterval(view, view);
                table.scrollRectToVisible(table.getCellRect(view, 0, true));
                return;
            }
        }
    }

    /**
     * Selects a voyage once the list has loaded, for example after it was planned.
     *
     * @param voyageId the voyage
     */
    public void select(int voyageId) {
        selectedId = voyageId;
        reload();
    }

    /** Shows the voyages that are held or have no route (FR-73). */
    public void showHeldAndBlocked() {
        filter.setSelectedItem(RECHECK);
    }

    /** Shows the active voyages again. */
    public void showActive() {
        filter.setSelectedItem(ACTIVE);
    }

    /**
     * Shows the active voyages and, once they are loaded, selects the newest unfinished voyage of a vessel.
     *
     * @param vesselId the vessel
     */
    public void showVoyageOfVessel(int vesselId) {
        pendingVesselId = vesselId;
        if (ACTIVE.equals(filter.getSelectedItem())) {
            reload();
        } else {
            filter.setSelectedItem(ACTIVE);
        }
    }

    /**
     * Selects the newest unfinished voyage of a vessel in the list as it is now, without loading it again;
     * nothing happens if that voyage is already selected.
     *
     * @param vesselId the vessel
     * @return {@code true} if the list shows such a voyage
     */
    public boolean selectVoyageOfVessel(int vesselId) {
        Voyage current = selected();
        if (current != null && current.getVessel().getVesselId() == vesselId && !DispatcherText.finished(current)) {
            return true;
        }
        Voyage found = model.rows().stream()
                .filter(v -> v.getVessel().getVesselId() == vesselId && !DispatcherText.finished(v))
                .max(java.util.Comparator.comparingInt(Voyage::getVoyageId))
                .orElse(null);
        if (found == null) {
            return false;
        }
        selectedId = found.getVoyageId();
        selectRow(selectedId);
        return true;
    }

    private MapSnapshot.VesselMark mark(Voyage voyage) {
        return markOf.apply(voyage.getVessel().getVesselId());
    }

    /** Draws the rows again, for example when the map shows a new snapshot; nothing is loaded. */
    public void repaintRows() {
        table.repaint();
    }

    /** @return the selected voyage, or {@code null} */
    public Voyage selected() {
        return UiKit.selected(table, model);
    }

    /** @return the table, for tests */
    JTable table() {
        return table;
    }

    /** @return the filter, for tests */
    JComboBox<String> filter() {
        return filter;
    }

    /** Shows a voyage without a route or with a failed fuel check in the warning colour. */
    private final class StatusRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected, boolean focus, int row,
                int column) {
            Component c = super.getTableCellRendererComponent(t, value, isSelected, focus, row, column);
            if (!isSelected) {
                Voyage voyage = model.rowAt(t.convertRowIndexToModel(row));
                boolean warn = DispatcherText.statusIsProblem(voyage, mark(voyage)) || DispatcherText.fuelShort(voyage);
                c.setForeground(warn ? Theme.ERROR : Theme.TEXT);
            }
            return c;
        }
    }
}
