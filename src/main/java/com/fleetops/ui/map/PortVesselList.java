package com.fleetops.ui.map;

import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.ui.common.Theme;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;

/**
 * The list of all vessels at one port, opened from the "+N" chip or the port's tile (approved extension "Port
 * cluster display", UI only). A fixed header "Port · N vessels" with a "Zoom to port" button and a close button
 * sits above a scrollable list, newest arrival first; each row shows the vessel's state marker, its name and its
 * state in words. Clicking a row or pressing Enter selects the vessel and keeps the list open; Escape or the close
 * button closes it. Clicks on the list never reach the map below it. The rows are replaced in place, so the
 * scroll position survives clock updates. It reads the snapshot only and holds no business logic.
 */
public final class PortVesselList extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Height of one row in pixels. */
    static final int ROW_HEIGHT = 26;
    /** The most rows shown before the list scrolls. */
    static final int MAX_ROWS = 8;
    /** The share of the map's height the list may use. */
    static final double MAX_HEIGHT_SHARE = 0.6;
    private static final int HEADER_HEIGHT = 34;
    private static final int WIDTH = 330;

    private final transient IntConsumer onSelect;
    private final transient Runnable onClose;
    /** The vessel marks shown in the list. */
    private final DefaultListModel<VesselMark> model = new DefaultListModel<>();
    /** The list. */
    private final JList<VesselMark> list = new JList<>(model);
    /** The scroll pane. */
    private final JScrollPane scroll = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    /** Shows the title. */
    private final JLabel title = new JLabel();
    /** The zoom button. */
    private final javax.swing.JButton zoomButton = new javax.swing.JButton("Zoom to port");
    /** The close button. */
    private final javax.swing.JButton closeButton = new javax.swing.JButton(new CloseIcon());
    /** Whether programmatic. */
    private boolean programmatic;
    /** The map height. */
    private int mapHeight = 600;
    /** The port id. */
    private int portId = -1;

    /**
     * Creates the list.
     *
     * @param onSelect called with the vessel id when a row is clicked or Enter is pressed
     * @param onClose called when Escape or the close button is pressed
     * @param onZoom called when "Zoom to port" is pressed
     */
    public PortVesselList(IntConsumer onSelect, Runnable onClose, Runnable onZoom) {
        super(new BorderLayout());
        this.onSelect = onSelect;
        this.onClose = onClose;
        // Listeners on the list itself, so a click or drag on it never reaches the map below (no pan, no close).
        MouseAdapter swallow = new MouseAdapter() {
        };
        addMouseListener(swallow);
        addMouseMotionListener(swallow);
        addMouseWheelListener(e -> { });
        setOpaque(true);
        setBackground(MapStyle.PANEL);
        setBorder(BorderFactory.createLineBorder(MapStyle.PANEL_BORDER));
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 6));
        title.setFont(MapPainter.BOX_BOLD_FONT);
        title.setForeground(Theme.TEXT);
        header.add(title, BorderLayout.CENTER);
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 0));
        actions.setOpaque(false);
        for (javax.swing.JButton button : new javax.swing.JButton[] {zoomButton, closeButton}) {
            button.setFocusable(false);
            button.setMargin(new java.awt.Insets(0, 6, 0, 6));
            button.setFont(MapPainter.BOX_FONT);
            actions.add(button);
        }
        zoomButton.setToolTipText("Zoom in on the port so the vessels stand around it");
        closeButton.setToolTipText("Close the list");
        closeButton.getAccessibleContext().setAccessibleName("Close");
        closeButton.setPreferredSize(new Dimension(26, 24));
        zoomButton.setPreferredSize(new Dimension(zoomButton.getPreferredSize().width, 24));
        zoomButton.addActionListener(e -> onZoom.run());
        closeButton.addActionListener(e -> PortVesselList.this.onClose.run());
        header.add(actions, BorderLayout.EAST);
        header.setPreferredSize(new Dimension(WIDTH, HEADER_HEIGHT));
        header.addMouseListener(swallow);
        add(header, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(ROW_HEIGHT);
        list.setCellRenderer(new Row());
        list.setFocusable(true);
        list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "chooseVessel");
        list.getActionMap().put("chooseVessel", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                chooseSelected();
            }
        });
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                "closeList");
        getActionMap().put("closeList", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                PortVesselList.this.onClose.run();
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0 && list.getCellBounds(index, index).contains(e.getPoint())) {
                    list.setSelectedIndex(index);
                    chooseSelected();
                }
            }
        });
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, MapStyle.PANEL_BORDER));
        scroll.getVerticalScrollBar().setUnitIncrement(ROW_HEIGHT);
        add(scroll, BorderLayout.CENTER);
    }

    private void chooseSelected() {
        VesselMark chosen = list.getSelectedValue();
        if (chosen != null && !programmatic) {
            onSelect.accept(chosen.vesselId());
        }
    }

    /**
     * Shows the vessels of a port. The rows are replaced in place; the scroll position and the selected row are
     * kept, and the selected vessel's row is brought into view.
     *
     * @param port the port
     * @param newestFirst the vessels at the port, newest arrival first
     * @param selectedId the vessel selected on the map, or {@code null}
     * @param mapHeight the height of the map in pixels, which limits the height of the list
     */
    public void show(PortMark port, List<VesselMark> newestFirst, Integer selectedId, int mapHeight) {
        this.mapHeight = mapHeight;
        boolean samePort = portId == port.portId();
        portId = port.portId();
        int scrollValue = samePort ? scroll.getVerticalScrollBar().getValue() : 0;
        title.setText(port.name() + " · " + newestFirst.size() + (newestFirst.size() == 1 ? " vessel" : " vessels"));
        programmatic = true;
        try {
            List<VesselMark> before = new ArrayList<>();
            for (int i = 0; i < model.size(); i++) {
                before.add(model.get(i));
            }
            if (!before.equals(newestFirst)) {
                if (before.size() == newestFirst.size()) {
                    for (int i = 0; i < newestFirst.size(); i++) {
                        model.setElementAt(newestFirst.get(i), i);
                    }
                } else {
                    model.clear();
                    newestFirst.forEach(model::addElement);
                }
            }
            list.clearSelection();
            for (int i = 0; i < model.size(); i++) {
                if (selectedId != null && model.get(i).vesselId() == selectedId) {
                    list.setSelectedIndex(i);
                }
            }
        } finally {
            programmatic = false;
        }
        applySize();
        scroll.getVerticalScrollBar().setValue(scrollValue);
        int selected = list.getSelectedIndex();
        if (selected >= 0 && (!samePort || selectedId != null)) {
            list.ensureIndexIsVisible(selected);
        }
    }

    private void applySize() {
        int rows = Math.min(model.size(), visibleRows());
        int height = HEADER_HEIGHT + rows * ROW_HEIGHT + 1;
        setPreferredSize(new Dimension(WIDTH, height));
        setSize(WIDTH, height);
        revalidate();
        repaint();
    }

    /** @return how many rows fit: at most {@value #MAX_ROWS}, and within 60 percent of the map's height */
    int visibleRows() {
        int byHeight = (int) ((mapHeight * MAX_HEIGHT_SHARE - HEADER_HEIGHT) / ROW_HEIGHT);
        return Math.max(1, Math.min(MAX_ROWS, byHeight));
    }

    /**
     * Returns the id of the port shown, or -1.
     *
     * @return the id of the port shown, or -1
     */
    public int portId() {
        return portId;
    }

    /** @return the list, for tests and keyboard focus */
    JList<VesselMark> rows() {
        return list;
    }

    /** @return the scroll pane, for tests */
    JScrollPane scrollPane() {
        return scroll;
    }

    /** @return the close button, for tests */
    javax.swing.JButton closeButton() {
        return closeButton;
    }

    /** @return the "Zoom to port" button, for tests */
    javax.swing.JButton zoomButton() {
        return zoomButton;
    }

    /** @return the text of the header, for tests */
    String headerText() {
        return title.getText();
    }

    /** Puts the keyboard focus on the rows so Up, Down and Enter work. */
    public void focusRows() {
        list.requestFocusInWindow();
    }

    /** The cross of the close button, drawn with Java2D (the fonts may have no such character). */
    private static final class CloseIcon implements javax.swing.Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.TEXT);
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 1, y + 1, x + 9, y + 9);
                g2.drawLine(x + 9, y + 1, x + 1, y + 9);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return 11;
        }

        @Override
        public int getIconHeight() {
            return 11;
        }
    }

    /** One row: the state marker, the name and the state in words. */
    private static final class Row extends JPanel implements javax.swing.ListCellRenderer<VesselMark> {
        private static final long serialVersionUID = 1L;
        private transient VesselMark vessel;

        Row() {
            setOpaque(true);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends VesselMark> list, VesselMark value, int index,
                boolean isSelected, boolean cellHasFocus) {
            vessel = value;
            setBackground(isSelected ? new Color(0xDC, 0xE8, 0xFC) : MapStyle.PANEL);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (vessel == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double cy = getHeight() / 2.0;
                Path2D triangle = new Path2D.Double();
                triangle.moveTo(18, cy - 8);
                triangle.lineTo(24, cy + 7);
                triangle.lineTo(18, cy + 4);
                triangle.lineTo(12, cy + 7);
                triangle.closePath();
                g2.setColor(MapStyle.vessel(vessel.state()));
                g2.fill(triangle);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(0.8f));
                g2.draw(triangle);
                g2.setFont(MapPainter.BOX_BOLD_FONT);
                g2.setColor(Theme.TEXT);
                java.awt.FontMetrics fm = g2.getFontMetrics();
                int baseline = (int) (cy + (fm.getAscent() - fm.getDescent()) / 2.0);
                String name = vessel.code() == null || vessel.code().isBlank() ? vessel.name()
                        : vessel.code() + " " + vessel.name();
                g2.drawString(name, 34, baseline);
                g2.setFont(MapPainter.BOX_FONT.deriveFont(Font.PLAIN));
                g2.setColor(Theme.TEXT_MUTED);
                g2.drawString(statusText(vessel), 160, baseline);
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * The state in words, as the Condition column of the fleet table says it, with a note when the port itself
     * lies in an active restricted area.
     *
     * @param vessel the vessel
     * @return for example "Low fuel" or "At port, waiting for a route · port in restricted area"
     */
    static String statusText(VesselMark vessel) {
        String text = vessel.state().label();
        return vessel.atPortZone() == null ? text : text + " · port in restricted area";
    }
}
