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

/** The Ports tab: list ports and add one by clicking the map (FR-16). */
public class PortsTab extends JPanel implements AdminTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 520;
    private static final String MAP_TITLE = "Ports";

    private final transient PortService ports;
    private final transient MapHost host;
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    private final RowTableModel<Port> model;
    private final JTable portTable;
    private final JTextField codeField = new JTextField();
    private final JTextField nameField = new JTextField();
    private final JTextField countryField = new JTextField();
    private final JLabel positionLabel = new JLabel("Not chosen yet");
    private final JButton pickButton = UiKit.secondary("Pick on map");
    private final JButton addButton = UiKit.primary("Add port");
    private final JButton newButton = UiKit.secondary("New port");
    private final JLabel formTitle = UiKit.subheading("New port");
    private transient GeoPoint position;
    private transient Port editing;
    private boolean picking;
    private transient java.util.function.Predicate<String> confirmMove =
            message -> UiKit.confirm(this, message, "Move the port");
    private boolean fromMap;

    /** Creates the tab. */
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

    void setConfirmMoveForTest(java.util.function.Predicate<String> answer) {
        confirmMove = answer;
    }

    void fillForTest(String name, String country, GeoPoint at) {
        nameField.setText(name);
        countryField.setText(country);
        position = at;
    }

    String formTitle() {
        return formTitle.getText();
    }

    JTable table() {
        return portTable;
    }
}
