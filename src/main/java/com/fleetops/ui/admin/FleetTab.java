package com.fleetops.ui.admin;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Objects;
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
import javax.swing.border.EmptyBorder;

/**
 * The Fleet tab: search and filter the vessels (FR-10), add a vessel (FR-07), edit one (FR-08) and retire
 * one (FR-09). The position is always picked on the map, never typed (FR-17, FR-23). Vessels whose imported
 * position is outside the navigable water have the status Position Invalid (FR-71); they are counted
 * above the list and corrected by clicking the map. Every rule (ranges, the FR-76 refusal to retire a
 * vessel with an unfinished voyage, positions in the water) is checked by {@link VesselService}.
 */
public class FleetTab extends JPanel implements AdminTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 470;
    private static final String ANY_STATUS = "Any status";
    private static final String MAP_TITLE = "Fleet";

    /** What the next click on the map is for. */
    private enum Picking { NONE, FORM_POSITION, CORRECTION }

    private final transient VesselService vessels;
    private final transient MapHost host;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());

    /** The vessels shown in the table. */
    private final RowTableModel<Vessel> model;
    /** The vessel table. */
    private final JTable vesselTable;
    /** The name filter text field. */
    private final JTextField nameFilter = new JTextField(10);
    /** The status filter combo box. */
    private final JComboBox<Object> statusFilter = new JComboBox<>();
    /** The cargo filter text field. */
    private final JTextField cargoFilter = new JTextField(10);
    /** Shows the invalid note. */
    private final WrappedLabel invalidNote = new WrappedLabel(" ", LEFT_WIDTH - 40);
    /** The "Correct position on map" button. */
    private final JButton correctButton = UiKit.secondary("Correct position on map");

    /** Shows the form title. */
    private final JLabel formTitle = UiKit.subheading("New vessel");
    /** The code text field. */
    private final JTextField codeField = new JTextField();
    /** The name text field. */
    private final JTextField nameField = new JTextField();
    /** The cargo text field. */
    private final JTextField cargoField = new JTextField();
    /** The speed text field. */
    private final JTextField speedField = new JTextField();
    /** The fuel text field. */
    private final JTextField fuelField = new JTextField();
    /** The capacity text field. */
    private final JTextField capacityField = new JTextField();
    /** The burn text field. */
    private final JTextField burnField = new JTextField();
    /** The heading text field. */
    private final JTextField headingField = new JTextField();
    /** The new status combo box. */
    private final JComboBox<VesselStatus> newStatusBox = new JComboBox<>(new VesselStatus[] {VesselStatus.IDLE,
        VesselStatus.RETIRED});
    /** The position label. */
    private final JLabel positionLabel = new JLabel("Not chosen yet");
    /** The "Pick on map" button. */
    private final JButton pickButton = UiKit.secondary("Pick on map");
    /** The "Add vessel" button. */
    private final JButton saveButton = UiKit.primary("Add vessel");
    /** The "New vessel" button. */
    private final JButton newButton = UiKit.secondary("New vessel");
    /** The "Retire" button. */
    private final JButton retireButton = UiKit.danger("Retire");

    private transient Vessel editing;
    private transient GeoPoint position;
    private transient Picking picking = Picking.NONE;
    /** True while a click on the map selects the row, so the map is not moved again. */
    private boolean fromMap;

    /**
     * Creates the tab.
     *
     * @param vessels the vessel service
     * @param host the shared map
     */
    public FleetTab(VesselService vessels, MapHost host) {
        super(new BorderLayout(12, 0));
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("ID", Vessel::getCode),
                new RowTableModel.Column<>("Name", Vessel::getName),
                new RowTableModel.Column<>("Cargo", Vessel::getCargoType),
                new RowTableModel.Column<>("Status", v -> MapFormat.words(v.getStatus())),
                new RowTableModel.Column<>("Fuel (t)", v -> UiKit.oneDecimal(v.getFuelCurrentT()))));
        vesselTable = new JTable(model);
        statusFilter.addItem(ANY_STATUS);
        for (VesselStatus status : VesselStatus.values()) {
            statusFilter.addItem(status);
        }
        statusFilter.setRenderer(statusRenderer());
        newStatusBox.setRenderer(statusRenderer());
        add(UiKit.column(leftColumn(), LEFT_WIDTH), BorderLayout.WEST);
        add(mapSlot, BorderLayout.CENTER);

        vesselTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        newButton.addActionListener(e -> startNew());
        saveButton.addActionListener(e -> saveVessel());
        retireButton.addActionListener(e -> retire());
        pickButton.addActionListener(e -> startPicking(Picking.FORM_POSITION));
        correctButton.addActionListener(e -> startPicking(Picking.CORRECTION));
        startNew();
    }

    /** Shows a status as words, for example "Position invalid". */
    private static DefaultListCellRenderer statusRenderer() {
        return new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                Object text = value instanceof VesselStatus s ? MapFormat.words(s) : value;
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        };
    }

    private JComponent leftColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);

        JPanel list = UiKit.card();
        list.setLayout(new BorderLayout(0, 8));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(UiKit.heading("Fleet"), BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(newButton);
        buttons.add(retireButton);
        top.add(buttons, BorderLayout.EAST);
        JPanel filters = new JPanel(new java.awt.GridLayout(2, 1, 0, 4));
        filters.setOpaque(false);
        JPanel firstRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        firstRow.setOpaque(false);
        firstRow.add(new JLabel("Name"));
        firstRow.add(nameFilter);
        firstRow.add(new JLabel("Cargo"));
        firstRow.add(cargoFilter);
        JPanel secondRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        secondRow.setOpaque(false);
        secondRow.add(new JLabel("Status"));
        secondRow.add(statusFilter);
        JButton search = UiKit.secondary("Search");
        search.addActionListener(e -> reload());
        nameFilter.addActionListener(e -> reload());
        cargoFilter.addActionListener(e -> reload());
        secondRow.add(search);
        filters.add(firstRow);
        filters.add(secondRow);
        JPanel north = new JPanel(new BorderLayout(0, 8));
        north.setOpaque(false);
        north.add(top, BorderLayout.NORTH);
        north.add(filters, BorderLayout.CENTER);
        list.add(north, BorderLayout.NORTH);
        JScrollPane tableScroll = UiKit.scroll(vesselTable);
        tableScroll.setPreferredSize(new Dimension(LEFT_WIDTH, 230));
        list.add(tableScroll, BorderLayout.CENTER);
        JPanel invalid = new JPanel(new BorderLayout(0, 4));
        invalid.setOpaque(false);
        invalidNote.setForeground(Theme.ERROR);
        invalid.add(invalidNote, BorderLayout.CENTER);
        JPanel correct = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        correct.setOpaque(false);
        correct.add(correctButton);
        invalid.add(correct, BorderLayout.SOUTH);
        list.add(invalid, BorderLayout.SOUTH);

        JPanel form = UiKit.card();
        form.setLayout(new BorderLayout(0, 6));
        form.add(formTitle, BorderLayout.NORTH);
        JPanel positionRow = new JPanel(new BorderLayout(8, 0));
        positionRow.setOpaque(false);
        positionRow.add(positionLabel, BorderLayout.CENTER);
        positionRow.add(pickButton, BorderLayout.EAST);
        UiKit.Form fields = new UiKit.Form()
                .add("Vessel ID", codeField)
                .add("Name", nameField)
                .add("Cargo type", cargoField)
                .add("Speed (knots)", speedField)
                .add("Fuel on board (t)", fuelField)
                .add("Tank capacity (t)", capacityField)
                .add("Own burn rate (t/NM)", burnField)
                .add("Heading (degrees)", headingField)
                .add("Status", newStatusBox)
                .add("Position", positionRow);
        JPanel save = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        save.setOpaque(false);
        save.add(saveButton);
        fields.wide(save);
        fields.wide(UiKit.hint("Tank capacity and own burn rate may be left empty; without its own burn rate "
                + "the vessel uses the default burn rate from the settings. The destination comes from the "
                + "vessel's voyage.", LEFT_WIDTH - 40));
        form.add(fields, BorderLayout.CENTER);

        list.setAlignmentX(LEFT_ALIGNMENT);
        form.setAlignmentX(LEFT_ALIGNMENT);
        column.add(list);
        column.add(Box.createVerticalStrut(12));
        column.add(form);
        return column;
    }

    @Override
    public void shown() {
        host.showIn(mapSlot, this);
        host.map().setTitle(MAP_TITLE);
        picking = Picking.NONE;
        reload();
    }

    /** Loads the vessels that match the filters in the background (FR-10). */
    public void reload() {
        String name = nameFilter.getText();
        VesselStatus status = statusFilter.getSelectedItem() instanceof VesselStatus s ? s : null;
        String cargo = cargoFilter.getText();
        int keep = editing == null ? 0 : editing.getVesselId();
        UiKit.run(this, () -> new Loaded(vessels.searchVessels(name, status, cargo),
                vessels.searchVessels(null, VesselStatus.POSITION_INVALID, null).size()), loaded -> {
                    model.setRows(loaded.vessels());
                    showInvalidCount(loaded.invalid());
                    select(keep);
                });
    }

    /** The vessels to list and how many have an invalid position. */
    private record Loaded(List<Vessel> vessels, int invalid) {
    }

    private void showInvalidCount(int invalid) {
        if (invalid == 0) {
            invalidNote.setPlainText("No vessel has an invalid position.");
            invalidNote.setForeground(Theme.TEXT_MUTED);
        } else {
            invalidNote.setPlainText((invalid == 1 ? "1 vessel has" : invalid + " vessels have")
                    + " a position outside the navigable water (status Position Invalid) and cannot be planned. "
                    + "Choose \"Position invalid\" in the status filter, select the vessel and click "
                    + "\"Correct position on map\".");
            invalidNote.setForeground(Theme.ERROR);
        }
    }

    private void select(int vesselId) {
        for (int i = 0; i < model.getRowCount(); i++) {
            if (model.rowAt(i).getVesselId() == vesselId) {
                int view = vesselTable.convertRowIndexToView(i);
                vesselTable.setRowSelectionInterval(view, view);
                return;
            }
        }
        startNew();
    }

    private void showSelected() {
        Vessel vessel = UiKit.selected(vesselTable, model);
        if (vessel == null) {
            return;
        }
        editing = vessel;
        formTitle.setText("Edit " + vessel.getCode() + " " + vessel.getName());
        codeField.setText(vessel.getCode());
        nameField.setText(vessel.getName());
        cargoField.setText(vessel.getCargoType());
        speedField.setText(UiKit.plain(vessel.getSpeedKnots()));
        fuelField.setText(UiKit.plain(vessel.getFuelCurrentT()));
        capacityField.setText(UiKit.plain(vessel.getFuelCapacityT()));
        burnField.setText(UiKit.plain(vessel.getFuelBurnPerNm()));
        headingField.setText(UiKit.plain(vessel.getHeading()));
        setPosition(vessel.getPosition());
        updateButtons();
        showOnMap(vessel);
    }

    /**
     * Selects the vessel of the selected row on the map (ring and info card) and centres the map on it at the
     * current zoom; a docked vessel outlines its port tile. Nothing moves while the map picks a position or when
     * the row was selected by a click on the map.
     */
    private void showOnMap(Vessel vessel) {
        if (!fromMap && host.map().getMode() == MapMode.VIEW) {
            host.map().selectVessel(vessel.getVesselId(), true);
        }
    }

    private void startNew() {
        editing = null;
        vesselTable.clearSelection();
        formTitle.setText("New vessel");
        for (JTextField field : new JTextField[] {codeField, nameField, cargoField, speedField, fuelField,
                capacityField, burnField, headingField}) {
            field.setText("");
        }
        headingField.setText("0");
        newStatusBox.setSelectedItem(VesselStatus.IDLE);
        setPosition(null);
        updateButtons();
    }

    private void updateButtons() {
        boolean creating = editing == null;
        saveButton.setText(creating ? "Add vessel" : "Save changes");
        newStatusBox.setEnabled(creating);
        retireButton.setEnabled(!creating && editing.getStatus() != VesselStatus.RETIRED);
        correctButton.setEnabled(!creating && editing.getStatus() == VesselStatus.POSITION_INVALID);
    }

    private void setPosition(GeoPoint point) {
        position = point;
        positionLabel.setText(point == null ? "Not chosen yet" : MapFormat.position(point));
    }

    private void startPicking(Picking what) {
        picking = what;
        host.map().setMode(MapMode.PICK_POINT);
        host.map().requestFocusInWindow();
        host.map().setTitle(what == Picking.CORRECTION ? "Click the corrected position of " + editing.getCode()
                : "Click the position of the vessel");
    }

    private void stopPicking() {
        picking = Picking.NONE;
        host.map().setMode(MapMode.VIEW);
        host.map().setTitle(MAP_TITLE);
    }

    @Override
    public void pointPicked(GeoPoint point) {
        Picking what = picking;
        stopPicking();
        if (what == Picking.FORM_POSITION) {
            setPosition(point);
        } else if (what == Picking.CORRECTION && editing != null) {
            int id = editing.getVesselId();
            UiKit.call(this, () -> vessels.updatePosition(id, point), () -> {
                reload();
                host.map().refresh();
            });
        }
    }

    @Override
    public void vesselSelected(VesselMark vessel) {
        if (vessel != null) {
            fromMap = true;
            try {
                select(vessel.vesselId());
            } finally {
                fromMap = false;
            }
        }
    }

    /** Adds the vessel in the form, or saves the changes of the selected vessel (FR-07, FR-08). */
    public void saveVessel() {
        String[] text = {codeField.getText(), nameField.getText(), cargoField.getText(), speedField.getText(),
            fuelField.getText(), capacityField.getText(), burnField.getText(), headingField.getText()};
        VesselStatus status = (VesselStatus) newStatusBox.getSelectedItem();
        GeoPoint at = position;
        Vessel before = editing;
        UiKit.run(this, () -> {
            Vessel v = new Vessel();
            v.setCode(text[0]);
            v.setName(text[1]);
            v.setCargoType(text[2]);
            v.setSpeedKnots(UiKit.number(text[3], "The speed"));
            v.setFuelCurrentT(UiKit.number(text[4], "The fuel on board"));
            v.setFuelCapacityT(UiKit.optionalNumber(text[5], "The tank capacity"));
            v.setFuelBurnPerNm(UiKit.optionalNumber(text[6], "The own burn rate"));
            v.setHeading(UiKit.number(text[7], "The heading"));
            v.setPosition(at);
            if (before == null) {
                v.setStatus(status);
                return vessels.addVessel(v);
            }
            return vessels.updateVessel(before.getVesselId(), v);
        }, saved -> {
            editing = saved;
            reload();
            host.map().refresh();
        });
    }

    private void retire() {
        if (editing == null || !UiKit.confirm(this, "Retire " + editing.getCode() + " " + editing.getName()
                + "? A retired vessel is kept for the history but cannot be assigned to new voyages.", "Retire")) {
            return;
        }
        int id = editing.getVesselId();
        UiKit.call(this, () -> vessels.retire(id), () -> {
            reload();
            host.map().refresh();
        });
    }

    /** Fills the form fields in the order they are shown, for tests. */
    void fillForm(String... values) {
        JTextField[] fields = {codeField, nameField, cargoField, speedField, fuelField, capacityField, burnField,
            headingField};
        for (int i = 0; i < fields.length && i < values.length; i++) {
            fields[i].setText(values[i]);
        }
    }

    /** Starts picking the form's position, as the "Pick on map" button does, for tests. */
    void pickFormPosition() {
        pickButton.doClick();
    }

    /** Starts correcting the selected vessel's position, as the button does, for tests. */
    void correctSelectedPosition() {
        correctButton.doClick();
    }

    /** @return the table of vessels, for tests */
    JTable table() {
        return vesselTable;
    }
}
