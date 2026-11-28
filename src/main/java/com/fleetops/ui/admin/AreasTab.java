package com.fleetops.ui.admin;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.VesselsInsideAreaException;
import com.fleetops.service.fleet.PolygonValidator;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/**
 * The Restricted Areas tab (FR-17 to FR-20, FR-66, FR-72), laid out as in the Administrator mockup: the
 * list and the details on the left, the map on the right. A new area is drawn on the map in
 * {@link MapMode#DRAW_POLYGON} mode; editing an area loads its corners into the drawing, where Backspace
 * removes corners from the end and clicks add new ones. Name, risk level and description are entered in
 * the form. Active areas are drawn in red; inactive ones as a grey dashed outline, which only the
 * Administrator's map gets (decided in the map service).
 *
 * <p>FR-66: creating, editing and activating are first sent without confirmation. If vessels lie inside
 * the area, {@link RestrictedAreaService} saves nothing and lists them; this tab shows the list in a
 * warning box and sends the same change again as confirmed only when the Administrator clicks the
 * confirm button. Deactivating never asks. The shape rules (at least 3 corners, no crossing edges) are the
 * service's.
 */
public class AreasTab extends JPanel implements AdminTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 470;
    private static final int VESSELS_INSIDE_COLUMN = 3;
    private static final String MAP_TITLE = "Restricted areas";
    private static final Color WARNING_BACKGROUND = new Color(0xFF, 0xF8, 0xE1);
    private static final Color WARNING_BORDER = new Color(0xE0, 0xB4, 0x4C);
    private static final Color WARNING_TEXT = new Color(0x7A, 0x4F, 0x01);

    /** A change that is sent to the service, first unconfirmed and then, after FR-66, confirmed. */
    @FunctionalInterface
    private interface Change {
        void send(boolean confirmed);
    }

    /**
     * What a merge is worked out from (approved extension "Merge overlapping zones"): the area being edited (0 for a
     * new one), the version the user loaded, and the form.
     */
    private record MergeInput(int areaId, int version, String name, String description, RiskLevel risk,
            List<GeoPoint> vertices) {
        static MergeInput of(RestrictedArea area) {
            return new MergeInput(area.getAreaId(), area.getVersion(), area.getName(), area.getDescription(),
                    area.getRiskLevel(), area.getVertices());
        }
    }

    private final transient RestrictedAreaService areas;
    private final transient MapHost host;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The restricted areas shown in the table. */
    private final RowTableModel<RestrictedArea> model;
    /** The area table. */
    private final JTable areaTable;

    /** The "Draw New Area" button. */
    private final JButton drawButton = UiKit.primary("Draw New Area");
    /** The "Edit" button. */
    private final JButton editButton = UiKit.secondary("Edit");
    /** The "Deactivate" button. */
    private final JButton activeButton = UiKit.secondary("Deactivate");
    /** The "Delete" button. */
    private final JButton deleteButton = UiKit.danger("Delete");
    /** The "Merge overlapping" button. */
    private final JButton mergeButton = UiKit.secondary("Merge overlapping");
    /** The active areas that already overlap others (kept until saved again), by id, with the names they overlap. */
    private transient java.util.Map<Integer, List<String>> overlaps = java.util.Map.of();
    /** How many vessels are inside each area now, by id, for the "Vessels inside" column. */
    private transient java.util.Map<Integer, Integer> vesselsInside = java.util.Map.of();
    /** Shows the merge dialog and answers the chosen name, or {@code null} to adjust the shape; replaced in tests. */
    private transient java.util.function.Function<RestrictedAreaService.MergeProposal, String> mergeDialog =
            this::askMerge;

    /** Shows the details title. */
    private final JLabel detailsTitle = UiKit.subheading("Area details");
    /** The name text field. */
    private final JTextField nameField = new JTextField();
    /** The risk combo box. */
    private final JComboBox<RiskLevel> riskBox = new JComboBox<>(RiskLevel.values());
    /** The description text field. */
    private final JTextField descriptionField = new JTextField();
    /** The corners label. */
    private final JLabel cornersLabel = new JLabel("0");
    /** Why the drawn shape cannot be saved, in the warning colour; empty while it can. */
    private final WrappedLabel shapeProblem = new WrappedLabel(" ", LEFT_WIDTH - 40);
    /** The shape problem plain. */
    private String shapeProblemPlain = "";
    /** The "Save Area" button. */
    private final JButton saveButton = UiKit.primary("Save Area");
    /** "Save as Inactive" of the mockup: a new area that is not used in routing until it is activated (FR-19). */
    private final JButton saveInactiveButton = UiKit.secondary("Save as Inactive");
    /** The "Cancel" button. */
    private final JButton cancelButton = UiKit.secondary("Cancel");

    /** The warning. */
    private final JPanel warning = new JPanel();
    /** Shows the warning title. */
    private final JLabel warningTitle = new JLabel();
    /** The warning label. */
    private final WrappedLabel warningText = new WrappedLabel(" ", LEFT_WIDTH - 70);
    /** The "Confirm and save" button. */
    private final JButton confirmButton = new JButton("Confirm and save");
    /** The "Cancel" button. */
    private final JButton warningCancel = UiKit.secondary("Cancel");

    /** The area being edited, or {@code null} while a new one is drawn or nothing is edited. */
    private transient RestrictedArea editing;
    /** Whether drawing. */
    private boolean drawing;
    /** True while a click on the map selects the row, so the map is not moved again. */
    private boolean fromMap;
    private transient Change pending;

    /**
     * Creates the tab.
     *
     * @param areas the restricted-area service
     * @param host the shared map
     */
    public AreasTab(RestrictedAreaService areas, MapHost host) {
        super(new BorderLayout(12, 0));
        this.areas = Objects.requireNonNull(areas, "areas");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Name", RestrictedArea::getName),
                new RowTableModel.Column<>("Risk level", a -> MapFormat.words(a.getRiskLevel())),
                new RowTableModel.Column<>("Status", this::status),
                new RowTableModel.Column<>("Vessels inside", a -> vesselsInside.getOrDefault(a.getAreaId(), 0)),
                new RowTableModel.Column<>("Description", RestrictedArea::getDescription)));
        areaTable = new JTable(model);
        areaTable.getColumnModel().getColumn(VESSELS_INSIDE_COLUMN).setCellRenderer(new VesselsInsideRenderer());
        riskBox.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                Object text = value instanceof RiskLevel r ? MapFormat.words(r) : value;
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        add(UiKit.column(leftColumn(), LEFT_WIDTH), BorderLayout.WEST);
        add(mapSlot, BorderLayout.CENTER);

        areaTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        drawButton.addActionListener(e -> drawRestrictedArea());
        editButton.addActionListener(e -> editSelected());
        activeButton.addActionListener(e -> toggleActive());
        deleteButton.addActionListener(e -> deleteSelected());
        mergeButton.addActionListener(e -> {
            RestrictedArea area = selectedArea();
            if (area != null) {
                editing = area;
                offerMerge(MergeInput.of(area));
            }
        });
        saveButton.addActionListener(e -> saveArea());
        saveInactiveButton.addActionListener(e -> saveAreaAsInactive());
        cancelButton.addActionListener(e -> stopDrawing());
        confirmButton.addActionListener(e -> confirmPending());
        warningCancel.addActionListener(e -> hideWarning());
        stopDrawing();
    }

    private JComponent leftColumn() {
        JPanel card = UiKit.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        mergeButton.setToolTipText("Merge the selected area with the active areas it overlaps into one area");
        for (JButton b : new JButton[] {drawButton, editButton, activeButton, deleteButton}) {
            buttons.add(b);
            buttons.add(Box.createHorizontalStrut(8));
        }
        JScrollPane tableScroll = UiKit.scroll(areaTable);
        tableScroll.setPreferredSize(new Dimension(LEFT_WIDTH, 170));
        tableScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 200));

        UiKit.Form form = new UiKit.Form()
                .add("Name", nameField)
                .add("Risk level", riskBox)
                .add("Description", descriptionField)
                .add("Corners", cornersLabel);
        shapeProblem.setForeground(Theme.ERROR);
        form.wide(shapeProblem);
        form.wide(UiKit.hint(SHAPE_HINT, LEFT_WIDTH - 40));

        JPanel save = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        save.setOpaque(false);
        save.add(saveButton);
        save.add(Box.createHorizontalStrut(8));
        save.add(saveInactiveButton);
        save.add(Box.createHorizontalStrut(8));
        save.add(cancelButton);

        // Its own row under the list: five buttons do not fit one row of the column.
        JPanel overlapRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        overlapRow.setOpaque(false);
        overlapRow.add(mergeButton);
        overlapRow.add(Box.createHorizontalStrut(8));
        overlapRow.add(UiKit.hint("For areas that already overlap (see Status).", LEFT_WIDTH - 200));
        JComponent[] rows = {UiKit.heading("Restricted Areas"), buttons, tableScroll, overlapRow, detailsTitle, form,
            warningBox(), save, UiKit.hint("Every change is checked against all planned and in-transit voyages "
                    + "(FR-21).", LEFT_WIDTH - 40)};
        for (JComponent c : rows) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            card.add(c);
            card.add(Box.createVerticalStrut(10));
        }
        return card;
    }

    private JComponent warningBox() {
        warning.setLayout(new BoxLayout(warning, BoxLayout.Y_AXIS));
        warning.setBackground(WARNING_BACKGROUND);
        warning.setBorder(new CompoundBorder(new LineBorder(WARNING_BORDER), new EmptyBorder(10, 12, 10, 12)));
        warningTitle.setFont(Theme.font(Font.BOLD, 14));
        warningTitle.setForeground(WARNING_TEXT);
        warningText.setForeground(Theme.TEXT);
        confirmButton.setBackground(Theme.ERROR);
        confirmButton.setForeground(Color.WHITE);
        confirmButton.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        actions.setOpaque(false);
        actions.add(warningCancel);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(confirmButton);
        for (JComponent c : new JComponent[] {warningTitle, warningText, actions}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            warning.add(c);
            warning.add(Box.createVerticalStrut(6));
        }
        warning.setVisible(false);
        return warning;
    }

    @Override
    public void shown() {
        host.showIn(mapSlot, this);
        stopDrawing();
        reload();
    }

    /** Loads all areas, active or not, in the background. */
    public void reload() {
        int keep = editing == null ? 0 : editing.getAreaId();
        UiKit.run(this, () -> new Loaded(areas.listAreas(), areas.overlapsBetweenActiveAreas(),
                areas.vesselsInsideByArea()), loaded -> {
            overlaps = loaded.overlaps();
            vesselsInside = loaded.vesselsInside();
            List<RestrictedArea> list = loaded.areas();
            model.setRows(list);
            for (int i = 0; i < model.getRowCount(); i++) {
                if (model.rowAt(i).getAreaId() == keep) {
                    int view = areaTable.convertRowIndexToView(i);
                    areaTable.setRowSelectionInterval(view, view);
                    return;
                }
            }
            areaTable.clearSelection();
            updateButtons();
        });
    }

    /** The areas and the overlaps between active areas, loaded together. */
    private record Loaded(List<RestrictedArea> areas, java.util.Map<Integer, List<String>> overlaps,
            java.util.Map<Integer, Integer> vesselsInside) {
    }

    /** Writes the "Vessels inside" count in the error colour when a vessel is inside the area. */
    private static final class VesselsInsideRenderer extends javax.swing.table.DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        VesselsInsideRenderer() {
            setHorizontalAlignment(LEFT);
        }

        @Override
        public java.awt.Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                boolean focus, int row, int column) {
            java.awt.Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            boolean any = value instanceof Integer n && n > 0;
            c.setForeground(selected ? table.getSelectionForeground() : any ? Theme.ERROR : table.getForeground());
            return c;
        }
    }

    /** The Status column: Active or Inactive, and the areas an active area already overlaps (kept until saved). */
    private String status(RestrictedArea area) {
        if (!area.isActive()) {
            return "Inactive";
        }
        List<String> others = overlaps.get(area.getAreaId());
        return others == null || others.isEmpty() ? "Active" : "Active · Overlaps " + String.join(", ", others);
    }

    private RestrictedArea selectedArea() {
        return UiKit.selected(areaTable, model);
    }

    private void showSelected() {
        if (drawing) {
            return;
        }
        RestrictedArea area = selectedArea();
        editing = area;
        hideWarning();
        if (area == null) {
            fillForm(null);
        } else {
            fillForm(area);
            cornersLabel.setText(String.valueOf(area.getVertices().size()));
        }
        updateButtons();
        showOnMap(area);
    }

    /**
     * Highlights the area of the selected row on the map (thicker outline) and zooms so it fits. Never while an
     * area is drawn or edited (this method is not reached then) or when a click on the map selected the row.
     */
    private void showOnMap(RestrictedArea area) {
        if (fromMap || host.map().getMode() != MapMode.VIEW) {
            return;
        }
        if (area == null) {
            host.map().clearPlaceSelection();
        } else {
            host.map().selectZone(area.getAreaId());
        }
    }

    /** An area was clicked on the map: its row is selected, the map stays where it is. Ignored while drawing. */
    @Override
    public void zoneSelected(com.fleetops.service.fleet.MapSnapshot.ZoneShape zone) {
        if (drawing) {
            return;
        }
        for (int i = 0; i < model.getRowCount(); i++) {
            if (model.rowAt(i).getAreaId() == zone.areaId()) {
                int view = areaTable.convertRowIndexToView(i);
                fromMap = true;
                try {
                    areaTable.setRowSelectionInterval(view, view);
                    areaTable.scrollRectToVisible(areaTable.getCellRect(view, 0, true));
                } finally {
                    fromMap = false;
                }
                return;
            }
        }
    }

    private void fillForm(RestrictedArea area) {
        nameField.setText(area == null ? "" : area.getName());
        riskBox.setSelectedItem(area == null ? RiskLevel.MEDIUM : area.getRiskLevel());
        descriptionField.setText(area == null || area.getDescription() == null ? "" : area.getDescription());
        cornersLabel.setText("0");
    }

    /** How the shape is drawn and edited with the mouse, and the overlap rule (approved extensions). */
    static final String SHAPE_HINT = "Click the map to add a corner. Double-click to close the shape. On a closed shape: "
            + "drag a corner to move it, drag the small square in the middle of an edge to add a corner, drag inside "
            + "to move the whole area, right-click a corner to delete it. Backspace removes the last corner, Escape "
            + "clears the drawing. Parts outside the navigable water are ignored. An area may not overlap another "
            + "active area: you are offered to merge them into one.";

    /** Shows why the drawn shape cannot be saved and enables Save only for a valid shape. */
    private void showShapeState() {
        String problem = drawing ? host.map().draftProblem() : null;
        shapeProblemPlain = problem == null ? "" : problem;
        shapeProblem.setPlainText(problem == null ? " " : problem);
        saveButton.setEnabled(drawing && problem == null);
        // A new area can be saved as inactive; an existing one is activated and deactivated with its own button.
        saveInactiveButton.setEnabled(drawing && problem == null && editing == null);
    }

    private void updateButtons() {
        RestrictedArea area = selectedArea();
        boolean selected = area != null && !drawing;
        drawButton.setEnabled(!drawing);
        editButton.setEnabled(selected);
        deleteButton.setEnabled(selected);
        activeButton.setEnabled(selected);
        activeButton.setText(area != null && !area.isActive() ? "Activate" : "Deactivate");
        mergeButton.setEnabled(selected && overlaps.containsKey(area.getAreaId()));
        for (JComponent c : new JComponent[] {nameField, riskBox, descriptionField, saveButton, cancelButton}) {
            c.setEnabled(drawing);
        }
        saveButton.setText(editing == null ? "Save Area" : "Save Changes");
        showShapeState();
    }

    /** Starts drawing a new area on the map (FR-17). */
    public void drawRestrictedArea() {
        areaTable.clearSelection();
        editing = null;
        fillForm(null);
        startDrawing(List.of(), "Drawing a new area: click to add corners, double-click to close");
        detailsTitle.setText("New area (not saved)");
        nameField.requestFocusInWindow();
    }

    private void editSelected() {
        RestrictedArea area = selectedArea();
        if (area == null) {
            return;
        }
        editing = area;
        fillForm(area);
        startDrawing(area.getVertices(), "Editing " + area.getName()
                + ": Backspace removes the last corner, clicks add corners, double-click closes");
        detailsTitle.setText("Edit " + area.getName());
    }

    private void startDrawing(List<GeoPoint> corners, String title) {
        hideWarning();
        drawing = true;
        // The drawing replaces the highlighted outline while it is edited.
        host.map().clearPlaceSelection();
        host.map().setMode(MapMode.DRAW_POLYGON);
        if (!corners.isEmpty()) {
            host.map().setDraftPolygon(corners, true);
        }
        cornersLabel.setText(String.valueOf(corners.size()) + (corners.isEmpty() ? "" : " (drawn on the map)"));
        host.map().setTitle(title);
        host.map().requestFocusInWindow();
        updateButtons();
    }

    private void stopDrawing() {
        drawing = false;
        hideWarning();
        host.map().setMode(MapMode.VIEW);
        host.map().setTitle(MAP_TITLE);
        detailsTitle.setText("Area details");
        showSelected();
        updateButtons();
    }

    @Override
    public void polygonChanged(List<GeoPoint> corners) {
        if (drawing) {
            cornersLabel.setText(corners.size() + (corners.isEmpty() ? "" : " (drawn on the map)"));
            showShapeState();
        }
    }

    @Override
    public void polygonClosed(List<GeoPoint> corners) {
        if (drawing) {
            cornersLabel.setText(corners.size() + " (closed)");
            showShapeState();
        }
    }

    /** Saves the drawn area as a new area or as the changes of the edited area (FR-17, FR-18, FR-66). */
    public void saveArea() {
        save(true);
    }

    /**
     * Saves the drawn new area as inactive: it is not used in routing or conflict checks until it is activated
     * (FR-19). FR-66 still lists the vessels inside before it is saved.
     */
    public void saveAreaAsInactive() {
        if (editing == null) {
            save(false);
        }
    }

    private void save(boolean active) {
        if (!drawing) {
            return;
        }
        String name = nameField.getText();
        String description = descriptionField.getText();
        RiskLevel risk = (RiskLevel) riskBox.getSelectedItem();
        List<GeoPoint> corners = host.map().getDraftPolygon();
        RestrictedArea before = editing;
        MergeInput merge = new MergeInput(before == null ? 0 : before.getAreaId(), before == null ? 0 : before.getVersion(),
                name, description, risk, corners);
        if (before == null && active) {
            send("Confirm and save", confirmed -> areas.createArea(name, description, risk, corners, confirmed), merge);
        } else if (before == null) {
            send("Confirm and save", confirmed -> areas.createArea(name, description, risk, corners, false, confirmed),
                    null);
        } else {
            send("Confirm and save", confirmed -> {
                PolygonValidator.validate(corners, false, "vertices");
                RestrictedArea edit = new RestrictedArea(name, description, risk, before.getCreatedBy(), corners);
                edit.setAreaId(before.getAreaId());
                edit.setVersion(before.getVersion());
                areas.update(edit, confirmed);
            }, merge);
        }
    }

    private void toggleActive() {
        RestrictedArea area = selectedArea();
        if (area == null) {
            return;
        }
        int id = area.getAreaId();
        editing = area;
        if (area.isActive()) {
            send(null, confirmed -> areas.setActive(id, false, false), null);
        } else {
            send("Confirm and activate", confirmed -> areas.setActive(id, true, confirmed), MergeInput.of(area));
        }
    }

    private void deleteSelected() {
        RestrictedArea area = selectedArea();
        if (area == null || !UiKit.confirm(this, "Delete the restricted area " + area.getName()
                + "? Alerts that refer to it are kept in the history.", "Delete")) {
            return;
        }
        int id = area.getAreaId();
        editing = null;
        UiKit.call(this, () -> areas.delete(id), this::afterChange);
    }

    /**
     * Sends a change without confirmation. If the service lists vessels inside the area (FR-66), the
     * warning box shows them and the confirm button sends the same change again as confirmed.
     */
    private void send(String confirmText, Change change, MergeInput merge) {
        Supplier<Boolean> unconfirmed = () -> {
            change.send(false);
            return Boolean.TRUE;
        };
        saveButton.setEnabled(false);
        Background.run(unconfirmed, done -> afterChange(), error -> {
            updateButtons();
            if (error instanceof VesselsInsideAreaException inside && confirmText != null) {
                showWarning(inside, confirmText, change);
            } else if (error instanceof com.fleetops.exception.OverlappingZoneException && merge != null) {
                offerMerge(merge);
            } else {
                ErrorDialogs.show(this, error);
            }
        });
    }

    /**
     * The shape overlaps active areas (approved extension "Merge overlapping zones"): the service works out the merge,
     * the Administrator sees the overlapped areas, the risk level (the highest, read-only) and a name to keep or
     * change, and chooses "Merge" or "Cancel (adjust the shape)". Merging is sent like any change, so FR-66 still
     * asks for the vessels inside the merged area. Cancelling keeps the drawing for adjusting.
     */
    private void offerMerge(MergeInput input) {
        Background.run(() -> areas.proposeMerge(input.areaId(), input.name(), input.description(), input.risk(),
                input.vertices()), proposal -> {
                    if (proposal.overlapped().isEmpty()) {
                        reload();
                        return;
                    }
                    String chosen = mergeDialog.apply(proposal);
                    if (chosen != null) {
                        send("Confirm and merge", confirmed -> areas.mergeArea(input.areaId(), input.version(),
                                input.name(), input.description(), input.risk(), input.vertices(), chosen, confirmed),
                                null);
                    }
                }, error -> ErrorDialogs.show(this, error));
    }

    /** The merge dialog: the overlapped areas, the merged risk level and description, and the name to keep. */
    private String askMerge(RestrictedAreaService.MergeProposal proposal) {
        javax.swing.JTextField name = new javax.swing.JTextField(proposal.name(), 24);
        String areasText = String.join(", ", proposal.overlapped().stream().map(RestrictedArea::getName).toList());
        UiKit.Form form = new UiKit.Form()
                .add("Overlaps", new WrappedLabel(areasText, 300))
                .add("Risk level", new JLabel(MapFormat.words(proposal.riskLevel())
                        + " (the highest of the areas; it cannot be lowered)"))
                .add("Name", name)
                .add("Description", new WrappedLabel(proposal.description() == null ? "-" : proposal.description(), 300));
        form.wide(UiKit.hint("Overlapping restricted areas are not allowed. Merge them into one area with this name, "
                + "or cancel and adjust the shape.", 380));
        Object[] options = {"Merge", "Cancel (adjust the shape)"};
        int answer = javax.swing.JOptionPane.showOptionDialog(this, form, "Merge overlapping areas",
                javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        return answer == 0 ? name.getText() : null;
    }

    private void showWarning(VesselsInsideAreaException inside, String confirmText, Change change) {
        pending = change;
        int n = inside.getVessels().size();
        warningTitle.setText((n == 1 ? "1 vessel is" : n + " vessels are") + " inside this area");
        StringBuilder text = new StringBuilder();
        for (String line : inside.getVessels()) {
            text.append(line).append('\n');
        }
        text.append("While the area is active, each of them gets a critical \"vessel inside restricted area\" alert "
                + "and needs an exit route. Do you want to continue?");
        warningText.setPlainText(text.toString());
        confirmButton.setText(confirmText);
        warning.setVisible(true);
        warning.revalidate();
        warning.repaint();
    }

    private void hideWarning() {
        pending = null;
        warning.setVisible(false);
    }

    private void confirmPending() {
        Change change = pending;
        if (change == null) {
            return;
        }
        hideWarning();
        UiKit.call(this, () -> change.send(true), this::afterChange);
    }

    private void afterChange() {
        drawing = false;
        hideWarning();
        host.map().setMode(MapMode.VIEW);
        host.map().setTitle(MAP_TITLE);
        detailsTitle.setText("Area details");
        // The map and the list load again in the background; once the map has the saved shape, it is fitted again
        // (otherwise it would be fitted to the shape from before the change, for example after a merge).
        refitAfterLoad = true;
        host.map().refresh();
        reload();
    }

    /** Set after a change, until the map has loaded the saved shapes. */
    private boolean refitAfterLoad;

    /** The map shows a new snapshot: after a change, the selected area is fitted again with its saved shape. */
    @Override
    public void snapshotLoaded(com.fleetops.service.fleet.MapSnapshot snapshot) {
        if (refitAfterLoad) {
            refitAfterLoad = false;
            showOnMap(selectedArea());
        }
    }

    /** Ends a change as after a save, for tests. */
    void afterChangeForTest() {
        afterChange();
    }

    /** @return why the drawn shape cannot be saved, or a blank text, for tests */
    String shapeProblemText() {
        return shapeProblemPlain;
    }

    /** @return whether Save is enabled, for tests */
    boolean canSave() {
        return saveButton.isEnabled();
    }

    /** @return whether "Save as Inactive" is enabled, for tests */
    boolean canSaveInactive() {
        return saveInactiveButton.isEnabled();
    }

    /**
     * Replaces the merge dialog, for tests.
     *
     * @param dialog receives the proposal and answers the chosen name, or {@code null} to cancel
     */
    void setMergeDialogForTest(java.util.function.Function<RestrictedAreaService.MergeProposal, String> dialog) {
        mergeDialog = dialog;
    }

    /** Clicks "Merge overlapping", for tests. */
    void mergeOverlappingForTest() {
        mergeButton.doClick();
    }

    /** @return whether "Merge overlapping" is enabled, for tests */
    boolean canMergeOverlapping() {
        return mergeButton.isEnabled();
    }

    /** @return the table of areas, for tests */
    JTable table() {
        return areaTable;
    }

    /** @return whether the FR-66 warning is shown, for tests */
    boolean isWarningShown() {
        return warning.isVisible();
    }

    /** @return the warning text, for tests */
    String warningText() {
        return warningText.getText();
    }

    /** Clicks Edit, for tests. */
    void editForTest() {
        editButton.doClick();
    }

    /** Clicks the Activate or Deactivate button, for tests. */
    void toggleActiveForTest() {
        activeButton.doClick();
    }

    /** Clicks the confirm button of the warning, for tests. */
    void confirmWarning() {
        confirmButton.doClick();
    }

    /** Fills the name of the area, for tests. */
    void setAreaName(String name) {
        nameField.setText(name);
    }
}
