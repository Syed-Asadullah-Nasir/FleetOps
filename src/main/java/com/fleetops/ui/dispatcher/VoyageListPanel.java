package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.dispatcher.VoyageFilter.Status;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;

/** The list of voyages in the Voyages tab (FR-31). */
public class VoyageListPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    static final String ALL_VESSELS = "All vessels";
    static final String NO_MATCH = "No voyages match these filters";
    static final String NO_VOYAGES = "No voyages yet";

    private final transient VoyageService voyages;
    private final transient Consumer<Voyage> onSelect;
    private final transient IntFunction<MapSnapshot.VesselMark> markOf;
    private final JComboBox<Status> statusBox = new JComboBox<>(Status.values());
    private final JComboBox<Object> vesselBox = new JComboBox<>(new Object[] {ALL_VESSELS});
    private final JTextField searchField = new JTextField(12);
    private final JButton clearButton = UiKit.secondary("Clear filters");
    private final RowTableModel<Voyage> model;
    private final JTable table;
    private final JLabel count = new JLabel(" ");
    private transient List<Voyage> loaded = List.of();
    private transient VoyageFilter filter = VoyageFilter.DEFAULT;
    private transient Map<Status, Integer> counts = new EnumMap<>(Status.class);
    private int sortColumn = -1;
    private boolean ascending = true;
    private Integer selectedId;
    private Integer pendingVesselId;
    private boolean pendingShow;
    private transient Voyage notified;
    private int lastRequest;
    private boolean reloading;
    private boolean updatingControls;

    /** Creates the list. */
    public VoyageListPanel(VoyageService voyages, FleetEventPublisher events, Consumer<Voyage> onSelect) {
        this(voyages, events, onSelect, vesselId -> null);
    }

    /** Creates the list with what the map knows about each vessel. */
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
        table = new EmptyMessageTable(model);
        table.setFillsViewportHeight(true);
        int[] widths = {45, 120, 110, 90, 150, 70, 130, 210};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(4).setCellRenderer(new StatusRenderer());
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setToolTipText("Click to sort by this column; click again to reverse");
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int view = table.getTableHeader().columnAtPoint(e.getPoint());
                if (view >= 0) {
                    sortBy(table.convertColumnIndexToModel(view));
                }
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !reloading) {
                Voyage voyage = selected();
                selectedId = voyage == null ? null : voyage.getVoyageId();
                notifySelection(voyage);
            }
        });

        statusBox.setRenderer(new StatusEntryRenderer());
        statusBox.setMaximumRowCount(Status.values().length);
        statusBox.setToolTipText("Show the voyages with this status; the number is how many there are");
        vesselBox.setRenderer(new VesselRenderer());
        vesselBox.setToolTipText("Show the voyages of one vessel");
        searchField.setToolTipText("Search by vessel, origin or destination port");
        clearButton.setToolTipText("Show the active voyages of every vessel again, newest first");
        statusBox.addActionListener(e -> {
            if (!updatingControls && statusBox.getSelectedItem() instanceof Status s) {
                filter = filter.withStatus(s);
                applyFilters();
            }
        });
        vesselBox.addActionListener(e -> {
            if (!updatingControls) {
                filter = filter.withVessel(vesselBox.getSelectedItem() instanceof Vessel v ? v.getVesselId() : null);
                applyFilters();
            }
        });
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                textChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                textChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                textChanged();
            }
        });
        clearButton.addActionListener(e -> clearFilters());

        JPanel title = new JPanel(new BorderLayout(8, 0));
        title.setOpaque(false);
        title.add(UiKit.heading("Voyages"), BorderLayout.WEST);
        count.setForeground(Theme.TEXT_MUTED);
        title.add(count, BorderLayout.EAST);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        filters.setOpaque(false);
        filters.add(statusBox);
        filters.add(vesselBox);
        filters.add(new JLabel("Search"));
        filters.add(searchField);
        filters.add(clearButton);
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        header.add(title, BorderLayout.NORTH);
        header.add(filters, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);
        javax.swing.JScrollPane scroll = UiKit.scroll(table);
        scroll.setPreferredSize(new Dimension(600, 180));
        add(scroll, BorderLayout.CENTER);
        statusBox.setSelectedItem(filter.status());
        updateHeaders();
        EventReload.attach(this, events, this::reload, FleetEventType.VOYAGE_CHANGED, FleetEventType.ZONE_CHANGED);
    }

    private void textChanged() {
        if (!updatingControls) {
            filter = filter.withText(searchField.getText());
            applyFilters();
        }
    }

    /** Loads every voyage in the background, then filters, sorts and keeps the selection. */
    public void reload() {
        int request = ++lastRequest;
        UiKit.run(this, voyages::listVoyages, list -> {
            // Loads can overlap; only the newest one is shown.
            if (request == lastRequest) {
                loaded = List.copyOf(list);
                refreshVesselChoices();
                applyFilters();
            }
        });
    }

    private void applyFilters() {
        if (pendingVesselId != null) {
            int vesselId = pendingVesselId;
            pendingVesselId = null;
            selectedId = loaded.stream()
                    .filter(v -> v.getVessel().getVesselId() == vesselId && !DispatcherText.finished(v))
                    .map(Voyage::getVoyageId)
                    .max(Integer::compare)
                    .orElse(null);
            pendingShow = selectedId != null;
        }
        if (pendingShow && selectedId != null) {
            pendingShow = false;
            showVoyage(selectedId);
        }
        List<Voyage> shown = VoyageSort.sort(filter.apply(loaded, this::hasActiveAlert), sortColumn, ascending);
        counts = filter.counts(loaded, this::hasActiveAlert);
        statusBox.repaint();
        clearButton.setEnabled(!filter.isDefault() || sortColumn >= 0);
        reloading = true;
        try {
            model.setRows(shown);
            count.setText(shown.size() + " of " + (loaded.size() == 1 ? "1 voyage" : loaded.size() + " voyages"));
            if (selectedId != null && shown.stream().noneMatch(v -> v.getVoyageId() == selectedId)) {
                selectedId = null;
            }
            selectRow(selectedId);
        } finally {
            reloading = false;
        }
        notifySelection(selected());
    }

    private void showVoyage(int voyageId) {
        Voyage voyage = loaded.stream().filter(v -> v.getVoyageId() == voyageId).findFirst().orElse(null);
        if (voyage == null || filter.test(voyage, hasActiveAlert(voyage))) {
            return;
        }
        VoyageFilter cleared = VoyageFilter.DEFAULT;
        if (!cleared.test(voyage, hasActiveAlert(voyage))) {
            cleared = cleared.withStatus(Status.ALL);
        }
        setFilterControls(cleared);
    }

    private void notifySelection(Voyage voyage) {
        if (voyage != notified) {
            notified = voyage;
            onSelect.accept(voyage);
        }
    }

    private boolean hasActiveAlert(Voyage voyage) {
        MapSnapshot.VesselMark mark = voyage.getVessel() == null ? null : mark(voyage);
        return mark != null && mark.alerts() != null && !mark.alerts().isEmpty();
    }

    private void refreshVesselChoices() {
        Integer keep = filter.vesselId();
        Map<Integer, Vessel> byId = new LinkedHashMap<>();
        loaded.stream()
                .map(Voyage::getVessel)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Vessel::getCode, Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(v -> byId.putIfAbsent(v.getVesselId(), v));
        DefaultComboBoxModel<Object> choices = new DefaultComboBoxModel<>();
        choices.addElement(ALL_VESSELS);
        byId.values().forEach(choices::addElement);
        updatingControls = true;
        try {
            vesselBox.setModel(choices);
            vesselBox.setSelectedItem(keep == null ? ALL_VESSELS : byId.getOrDefault(keep, null));
            if (keep != null && !byId.containsKey(keep)) {
                vesselBox.setSelectedItem(ALL_VESSELS);
                filter = filter.withVessel(null);
            }
        } finally {
            updatingControls = false;
        }
    }

    private void setFilterControls(VoyageFilter next) {
        filter = next;
        updatingControls = true;
        try {
            statusBox.setSelectedItem(next.status());
            Object vessel = ALL_VESSELS;
            for (int i = 0; next.vesselId() != null && i < vesselBox.getItemCount(); i++) {
                if (vesselBox.getItemAt(i) instanceof Vessel v && v.getVesselId() == next.vesselId()) {
                    vessel = v;
                }
            }
            vesselBox.setSelectedItem(vessel);
            if (!searchField.getText().equals(next.text())) {
                searchField.setText(next.text());
            }
        } finally {
            updatingControls = false;
        }
    }

    /** Resets the status, vessel, text and sort to the defaults: the active voyages of every vessel, newest first. */
    public void clearFilters() {
        setFilterControls(VoyageFilter.DEFAULT);
        sortColumn = -1;
        ascending = true;
        updateHeaders();
        applyFilters();
    }

    void sortBy(int column) {
        if (column == sortColumn) {
            ascending = !ascending;
        } else {
            sortColumn = column;
            ascending = true;
        }
        updateHeaders();
        applyFilters();
    }

    private void updateHeaders() {
        for (int i = 0; i < table.getColumnModel().getColumnCount(); i++) {
            TableColumn column = table.getColumnModel().getColumn(i);
            String name = model.getColumnName(column.getModelIndex());
            column.setHeaderValue(column.getModelIndex() == sortColumn ? name + (ascending ? " ▲" : " ▼") : name);
        }
        table.getTableHeader().repaint();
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

    /** Selects a voyage once loaded, clearing filters that would hide it. */
    public void select(int voyageId) {
        selectedId = voyageId;
        pendingShow = true;
        reload();
    }

    /** Shows every voyage that needs attention: held, without a route, or with an active alert (FR-73). */
    public void showHeldAndBlocked() {
        setFilterControls(VoyageFilter.DEFAULT.withStatus(Status.NEEDS_ATTENTION));
        applyFilters();
    }

    /** Shows the active voyages again; the vessel and text filters stay. */
    public void showActive() {
        setFilterControls(filter.withStatus(Status.ACTIVE));
        applyFilters();
    }

    /** Reloads and selects the newest unfinished voyage of a vessel. */
    public void showVoyageOfVessel(int vesselId) {
        pendingVesselId = vesselId;
        reload();
    }

    /** Selects the newest unfinished voyage of a vessel without reloading. */
    public boolean selectVoyageOfVessel(int vesselId) {
        Voyage current = selected();
        if (current != null && current.getVessel().getVesselId() == vesselId && !DispatcherText.finished(current)) {
            return true;
        }
        Voyage found = model.rows().stream()
                .filter(v -> v.getVessel().getVesselId() == vesselId && !DispatcherText.finished(v))
                .max(Comparator.comparingInt(Voyage::getVoyageId))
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

    /** Redraws the rows and counts after a new map snapshot. */
    public void repaintRows() {
        List<Voyage> shown = VoyageSort.sort(filter.apply(loaded, this::hasActiveAlert), sortColumn, ascending);
        if (shown.equals(model.rows())) {
            counts = filter.counts(loaded, this::hasActiveAlert);
            statusBox.repaint();
            table.repaint();
        } else {
            applyFilters();
        }
    }

    /** Returns the selected voyage, or null. */
    public Voyage selected() {
        return UiKit.selected(table, model);
    }

    VoyageFilter currentFilter() {
        return filter;
    }

    JTable table() {
        return table;
    }

    JComboBox<Status> filter() {
        return statusBox;
    }

    JComboBox<Object> vesselFilter() {
        return vesselBox;
    }

    JTextField searchField() {
        return searchField;
    }

    JButton clearButton() {
        return clearButton;
    }

    String statusLabel(Status status) {
        return status.label(counts.getOrDefault(status, 0));
    }

    String emptyMessage() {
        if (model.getRowCount() > 0) {
            return null;
        }
        return loaded.isEmpty() ? NO_VOYAGES : NO_MATCH;
    }

    private final class EmptyMessageTable extends JTable {

        private static final long serialVersionUID = 1L;

        EmptyMessageTable(RowTableModel<Voyage> tableModel) {
            super(tableModel);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            String message = emptyMessage();
            if (message == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Theme.TEXT_MUTED);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(message, (getWidth() - fm.stringWidth(message)) / 2, 30);
            } finally {
                g2.dispose();
            }
        }
    }

    private final class StatusEntryRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected,
                boolean focus) {
            Object text = value instanceof Status s ? statusLabel(s) : value;
            return super.getListCellRendererComponent(list, text, index, isSelected, focus);
        }
    }

    private static final class VesselRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected,
                boolean focus) {
            Object text = value instanceof Vessel v ? DispatcherText.vessel(v) : value;
            return super.getListCellRendererComponent(list, text, index, isSelected, focus);
        }
    }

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
