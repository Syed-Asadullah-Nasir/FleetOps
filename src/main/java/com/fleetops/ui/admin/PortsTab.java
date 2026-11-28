package com.fleetops.ui.admin;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.service.fleet.PortService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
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
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;

/**
 * The Ports tab: the list of ports with their names and coordinates (FR-16), and adding a port whose
 * location is picked on the map. Selecting a row edits that port (approved extension "Edit ports"): name, country
 * and location; the port ID stays. Moving a port that unfinished voyages use asks for a confirmation first. The SRS has no editing or retiring of ports; ports come from the fleet
 * file import (FR-12). {@link PortService} checks every field and the position.
 */
public class PortsTab extends JPanel implements AdminTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 520;
    private static final String MAP_TITLE = "Ports";

    private final transient PortService ports;
    private final transient MapHost host;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The ports shown in the table. */
    private final RowTableModel<Port> model;
    /** The port table. */
    private final JTable portTable;
    /** The code text field. */
    private final JTextField codeField = new JTextField();
    /** The name text field. */
    private final JTextField nameField = new JTextField();
    /** The country text field. */
    private final JTextField countryField = new JTextField();
    /** The position label. */
    private final JLabel positionLabel = new JLabel("Not chosen yet");
    /** The "Pick on map" button. */
    private final JButton pickButton = UiKit.secondary("Pick on map");
    /** The "Add port" button. */
    private final JButton addButton = UiKit.primary("Add port");
    /** The "New port" button. */
    private final JButton newButton = UiKit.secondary("New port");
    /** Shows the form title. */
    private final JLabel formTitle = UiKit.subheading("New port");
    private transient GeoPoint position;
    private transient Port editing;
    /** Whether picking. */
    private boolean picking;
    /** Asks the Administrator to confirm moving a port that voyages use; replaced in tests. */
    private transient java.util.function.Predicate<String> confirmMove =
            message -> UiKit.confirm(this, message, "Move the port");
    /** True while a click on the map selects the row, so the map is not moved again. */
    private boolean fromMap;

    /**
     * Creates the tab.
     *
     * @param ports the port service
     * @param host the shared map
     */
    public PortsTab(PortService ports, MapHost host) {
        super(new BorderLayout(12, 0));
        this.ports = Objects.requireNonNull(ports, "ports");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("ID", Port::getCode),
                new RowTableModel.Column<>("Name", Port::getName),
                new RowTableModel.Column<>("Country", Port::getCountry),
                new RowTableModel.Column<>("Position", p -> MapFormat.position(p.getLocation())),
                new RowTableModel.Column<>("Active", p -> p.isActive() ? "Yes" : "No")));
        portTable = new JTable(model);
        int[] widths = {60, 120, 70, 190, 50};
        for (int i = 0; i < widths.length; i++) {
            portTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        add(leftColumn(), BorderLayout.WEST);
        add(mapSlot, BorderLayout.CENTER);
        pickButton.addActionListener(e -> {
            picking = true;
            host.map().setMode(MapMode.PICK_POINT);
            host.map().setTitle("Click the location of the new port");
            host.map().requestFocusInWindow();
        });
        addButton.addActionListener(e -> {
            if (editing == null) {
                addPort();
            } else {
                savePort(false);
            }
        });
        newButton.addActionListener(e -> startNew());
        portTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
                showSelectedOnMap();
            }
        });
    }

    /** Fills the form with the selected port to edit it, or empties it for a new port. */
    private void showSelected() {
        Port port = UiKit.selected(portTable, model);
        if (port == null) {
            return;
        }
        editing = port;
        formTitle.setText("Edit " + port.getCode() + " " + port.getName());
        codeField.setText(port.getCode());
        codeField.setEnabled(false);
        codeField.setToolTipText("The port ID cannot be changed");
        nameField.setText(port.getName());
        countryField.setText(port.getCountry() == null ? "" : port.getCountry());
        position = port.getLocation();
        positionLabel.setText(MapFormat.position(position));
        addButton.setText("Save changes");
        newButton.setVisible(true);
    }

    private void startNew() {
        editing = null;
        portTable.clearSelection();
        formTitle.setText("New port");
        codeField.setEnabled(true);
        codeField.setToolTipText(null);
        codeField.setText("");
        nameField.setText("");
        countryField.setText("");
        position = null;
        positionLabel.setText("Not chosen yet");
        addButton.setText("Add port");
        newButton.setVisible(false);
    }

    /**
     * Saves the name, country and location of the port being edited. If the service answers that unfinished voyages
     * use a moved port, the Administrator sees them and can confirm; the edit is then sent again as confirmed.
     *
     * @param confirmed whether moving a port that voyages use was confirmed
     */
    void savePort(boolean confirmed) {
        if (editing == null) {
            return;
        }
        int id = editing.getPortId();
        String name = nameField.getText();
        String country = countryField.getText().isBlank() ? null : countryField.getText();
        GeoPoint at = position;
        addButton.setEnabled(false);
        com.fleetops.ui.common.Background.run(() -> ports.updatePort(id, name, country, at, confirmed), saved -> {
            addButton.setEnabled(true);
            reloadKeeping(saved.getPortId());
            host.map().refresh();
        }, error -> {
            addButton.setEnabled(true);
            if (error instanceof com.fleetops.exception.PortInUseException inUse && !confirmed) {
                if (confirmMove.test(inUse.getMessage())) {
                    savePort(true);
                }
            } else {
                com.fleetops.ui.common.ErrorDialogs.show(this, error);
            }
        });
    }

    /** Loads the ports again and selects one of them. */
    private void reloadKeeping(int portId) {
        UiKit.run(this, ports::listPorts, list -> {
            model.setRows(list);
            for (int i = 0; i < model.getRowCount(); i++) {
                if (model.rowAt(i).getPortId() == portId) {
                    int view = portTable.convertRowIndexToView(i);
                    portTable.setRowSelectionInterval(view, view);
                    return;
                }
            }
            startNew();
        });
    }

    /**
     * Highlights the port of the selected row on the map (a ring) and centres the map on it; not while a
     * position is picked or when a click on the map selected the row.
     */
    private void showSelectedOnMap() {
        Port port = UiKit.selected(portTable, model);
        if (fromMap || host.map().getMode() != MapMode.VIEW) {
            return;
        }
        if (port == null) {
            host.map().clearPlaceSelection();
        } else {
            host.map().selectPort(port.getPortId());
        }
    }

    /** A port was clicked on the map: its row is selected, the map stays where it is. */
    @Override
    public void portSelected(com.fleetops.service.fleet.MapSnapshot.PortMark port) {
        for (int i = 0; i < model.getRowCount(); i++) {
            if (model.rowAt(i).getPortId() == port.portId()) {
                int view = portTable.convertRowIndexToView(i);
                fromMap = true;
                try {
                    portTable.setRowSelectionInterval(view, view);
                    portTable.scrollRectToVisible(portTable.getCellRect(view, 0, true));
                } finally {
                    fromMap = false;
                }
                return;
            }
        }
    }

    private JComponent leftColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);
        column.setPreferredSize(new Dimension(LEFT_WIDTH, 10));

        JPanel list = UiKit.card();
        list.setLayout(new BorderLayout(0, 8));
        list.add(UiKit.heading("Ports"), BorderLayout.NORTH);
        JScrollPane scroll = UiKit.scroll(portTable);
        scroll.setPreferredSize(new Dimension(LEFT_WIDTH, 300));
        list.add(scroll, BorderLayout.CENTER);

        JPanel form = UiKit.card();
        form.setLayout(new BorderLayout(0, 6));
        JPanel formTop = new JPanel(new BorderLayout());
        formTop.setOpaque(false);
        formTop.add(formTitle, BorderLayout.WEST);
        newButton.setVisible(false);
        formTop.add(newButton, BorderLayout.EAST);
        form.add(formTop, BorderLayout.NORTH);
        JPanel positionRow = new JPanel(new BorderLayout(8, 0));
        positionRow.setOpaque(false);
        positionRow.add(positionLabel, BorderLayout.CENTER);
        positionRow.add(pickButton, BorderLayout.EAST);
        UiKit.Form fields = new UiKit.Form()
                .add("Port ID", codeField)
                .add("Name", nameField)
                .add("Country", countryField)
                .add("Location", positionRow);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(addButton);
        fields.wide(buttons);
        fields.wide(UiKit.hint("The country may be left empty. Ports are normally imported from the fleet "
                + "file in the Data Import tab. Select a port in the list to edit its name, country or position; "
                + "the port ID stays.", LEFT_WIDTH - 40));
        form.add(fields, BorderLayout.CENTER);

        list.setAlignmentX(LEFT_ALIGNMENT);
        form.setAlignmentX(LEFT_ALIGNMENT);
        column.add(list);
        column.add(Box.createVerticalStrut(12));
        column.add(form);
        column.add(Box.createVerticalGlue());
        return column;
    }

    @Override
    public void shown() {
        host.showIn(mapSlot, this);
        host.map().setTitle(MAP_TITLE);
        picking = false;
        reload();
    }

    /** Loads the ports in the background (FR-16). */
    public void reload() {
        reloadKeeping(editing == null ? -1 : editing.getPortId());
    }

    @Override
    public void pointPicked(GeoPoint point) {
        if (!picking) {
            return;
        }
        picking = false;
        position = point;
        positionLabel.setText(MapFormat.position(point));
        host.map().setMode(MapMode.VIEW);
        host.map().setTitle(MAP_TITLE);
    }

    private void addPort() {
        String code = codeField.getText();
        String name = nameField.getText();
        String country = countryField.getText().isBlank() ? null : countryField.getText();
        GeoPoint at = position;
        UiKit.run(this, () -> ports.addPort(new Port(code, name, country, at)), saved -> {
            codeField.setText("");
            nameField.setText("");
            countryField.setText("");
            position = null;
            positionLabel.setText("Not chosen yet");
            reload();
            host.map().refresh();
        });
    }

    /**
     * Replaces the confirmation asked before moving a port that voyages use, for tests.
     *
     * @param answer receives the message and answers yes or no
     */
    void setConfirmMoveForTest(java.util.function.Predicate<String> answer) {
        confirmMove = answer;
    }

    /** Fills the edit form, as typing and a click on the map do, for tests. */
    void fillForTest(String name, String country, GeoPoint at) {
        nameField.setText(name);
        countryField.setText(country);
        position = at;
    }

    /** @return the form's title, for tests */
    String formTitle() {
        return formTitle.getText();
    }

    /** @return the table of ports, for tests */
    JTable table() {
        return portTable;
    }
}
