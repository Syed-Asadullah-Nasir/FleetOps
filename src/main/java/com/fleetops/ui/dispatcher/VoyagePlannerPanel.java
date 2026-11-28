package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * The Voyages tab of the Dispatcher screen, laid out as in the voyage planner mockup. On the left the form to
 * plan a voyage: vessel, origin (the vessel's current position or a port), destination port and departure
 * time (FR-23); origin and destination can be chosen by clicking near a port on the map, never by typing
 * coordinates. "Calculate route" plans the voyage with {@link VoyageService#planVoyage}, which saves it as
 * Planned with its route, distance, arrival time and fuel check (FR-25, FR-33 to FR-37), or with the route
 * status No route and the cause (FR-26, FR-75). Below the form the selected voyage with its actions and,
 * without a route, the options (FR-27 to FR-29, FR-68). On the right the live map and the list of voyages.
 *
 * <p>Every check is done by {@link VoyageService} (one active voyage per vessel, not retired, fuel on board,
 * origin and destination different, ...); the form shows its messages as they are (NFR-06, NFR-11). Slow calls
 * run in the background (NFR-01, NFR-03).
 */
public class VoyagePlannerPanel extends JPanel implements DispatcherTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int LEFT_WIDTH = 500;
    private static final String MAP_TITLE = "Voyage planner";
    /** The origin "current position" of a vessel at sea (shown as a read-only line). */
    static final String AT_SEA = "Current position, at sea";

    private final transient VoyageService voyages;
    private final transient VesselService vessels;
    private final transient PortService ports;
    private final transient MapHost host;
    /** The vessel combo box. */
    private final JComboBox<Vessel> vesselCombo = new JComboBox<>();
    /** The origin combo box. */
    private final JComboBox<Object> originCombo = new JComboBox<>();
    /** The destination combo box. */
    private final JComboBox<Port> destCombo = new JComboBox<>();
    /** The departure text field. */
    private final JTextField departureField = new JTextField();
    /** The speed label. */
    private final JLabel speedValue = new JLabel("-");
    /** The fuel label. */
    private final JLabel fuelValue = new JLabel("-");
    /** Shows the form title. */
    private final JLabel formTitle = UiKit.heading("Plan Voyage");
    /** The origin of a vessel at sea: its current position only, as a read-only line (origin rule). */
    private final JLabel originLine = new JLabel(AT_SEA);
    /** The origin row. */
    private final JPanel originRow = new JPanel(new java.awt.CardLayout());
    /** The "Pick on map" button. */
    private final JButton pickDestButton = UiKit.secondary("Pick on map");
    /** The "Calculate Route" button. */
    private final JButton calculateButton = UiKit.primary("Calculate Route");
    /** The "Stop editing" button. */
    private final JButton stopEditButton = UiKit.secondary("Stop editing");
    /** The "Recalculate all" button. */
    private final JButton recalculateAllButton = UiKit.secondary("Recalculate all");
    /** The recalculate progress. */
    private final javax.swing.JProgressBar recalculateProgress = new javax.swing.JProgressBar();
    /** Shows the recalculate status. */
    private final JLabel recalculateStatus = new JLabel(" ");
    private transient com.fleetops.service.voyage.RecalculationSummary lastRecalculation;
    /** Whether show summary dialog. */
    private boolean showSummaryDialog = true;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The form map split pane. */
    private final JSplitPane formMapSplit;
    /** The map list split pane. */
    private final JSplitPane mapListSplit;
    /** The list. */
    private final VoyageListPanel list;
    /** The detail. */
    private final VoyageDetailPanel detail;
    private final transient Map<Integer, String> routeMessages = new HashMap<>();
    /** The voyage card. */
    private JPanel voyageCard;
    private transient List<Port> portChoices = List.of();
    private transient Voyage editing;
    /** The pending vessel id. */
    private Integer pendingVesselId;
    /** The origin port to select once the origins of the vessel are loaded (editing a voyage), or {@code null}. */
    private transient Port pendingOrigin;
    /** The origin request. */
    private int originRequest;
    /** The picking. */
    private Pick picking = Pick.NONE;

    /** What a click on the map chooses (the destination only; the origin is where the vessel is). */
    private enum Pick { NONE, DESTINATION }

    /**
     * Creates the tab. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param vessels the vessel service (the vessels to choose from)
     * @param ports the port service (origin and destination)
     * @param host the shared map
     * @param events where the services announce changes; {@code null} for tests
     */
    public VoyagePlannerPanel(VoyageService voyages, VesselService vessels, PortService ports, MapHost host,
            FleetEventPublisher events) {
        super(new BorderLayout());
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.host = Objects.requireNonNull(host, "host");
        setBackground(Theme.BACKGROUND);
        list = new VoyageListPanel(voyages, events, this::voyageSelected, vesselId -> host.map().getSnapshot().vessel(vesselId));
        detail = new VoyageDetailPanel(voyages, this::voyageChanged, this::startEditing,
                vesselId -> host.map().getSnapshot().vessel(vesselId));

        vesselCombo.setRenderer(new Renderer());
        originCombo.setRenderer(new Renderer());
        destCombo.setRenderer(new Renderer());
        vesselCombo.addActionListener(e -> {
            showVessel();
            loadOrigins();
        });
        departureField.setToolTipText("Year-month-day hours:minutes, for example 2026-12-01 08:00");
        departureField.setText(DispatcherText.departure(LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1)));
        originRow.setOpaque(false);
        originRow.add(originCombo, "choice");
        originRow.add(originLine, "line");
        pickDestButton.addActionListener(e -> pick(Pick.DESTINATION, "Click near the destination port"));
        calculateButton.addActionListener(e -> onCalculate());
        stopEditButton.addActionListener(e -> stopEditing());
        stopEditButton.setVisible(false);

        JPanel listCard = UiKit.card();
        listCard.setLayout(new BorderLayout(0, 8));
        listCard.add(list, BorderLayout.CENTER);
        listCard.add(recalculateBar(), BorderLayout.SOUTH);
        // Both splitters can be dragged or folded with their arrows; a JSplitPane keeps its divider while the
        // screen is open, also when the shared map moves to another tab and back.
        mapListSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mapSlot, listCard);
        mapListSplit.setResizeWeight(0.62);
        mapListSplit.setOneTouchExpandable(true);
        mapListSplit.setBorder(null);
        mapListSplit.setOpaque(false);
        JComponent left = UiKit.column(leftColumn(), LEFT_WIDTH);
        left.setMinimumSize(new Dimension(0, 0));
        formMapSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, mapListSplit);
        formMapSplit.setResizeWeight(0);
        formMapSplit.setOneTouchExpandable(true);
        formMapSplit.setBorder(null);
        formMapSplit.setOpaque(false);
        formMapSplit.setDividerSize(10);
        mapListSplit.setDividerSize(10);
        setBorder(new EmptyBorder(12, 6, 12, 12));
        add(formMapSplit, BorderLayout.CENTER);
    }

    private JComponent leftColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);

        JPanel form = UiKit.card();
        form.setLayout(new BorderLayout(0, 8));
        form.add(formTitle, BorderLayout.NORTH);
        UiKit.Form fields = new UiKit.Form()
                .add("Vessel", vesselCombo)
                .add("Origin", originRow)
                .add("Destination", withButton(destCombo, pickDestButton))
                .add("Departure", departureField)
                .add("Speed", speedValue)
                .add("Fuel on board", fuelValue);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(calculateButton);
        buttons.add(stopEditButton);
        fields.wide(buttons);
        fields.wide(UiKit.hint("Speed and fuel come from the vessel; the Vessel Operator reports them. "
                + "Departure as year-month-day hours:minutes.", LEFT_WIDTH - 50));
        form.add(fields, BorderLayout.CENTER);

        JPanel voyageCard = UiKit.card();
        voyageCard.setLayout(new BorderLayout());
        voyageCard.add(detail, BorderLayout.CENTER);

        form.setAlignmentX(LEFT_ALIGNMENT);
        voyageCard.setAlignmentX(LEFT_ALIGNMENT);
        column.add(form);
        column.add(Box.createVerticalStrut(12));
        column.add(voyageCard);
        this.voyageCard = voyageCard;
        // At the top of the scroll pane, so the cards keep their height when the column is shorter than the view.
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(column, BorderLayout.NORTH);
        return top;
    }

    /**
     * The bar under the voyage list with "Recalculate all" (approved extension): it recalculates every unfinished
     * voyage on request, never automatically, with a progress bar while it runs.
     */
    private JComponent recalculateBar() {
        JPanel bar = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        bar.setOpaque(false);
        recalculateAllButton.setToolTipText("Recalculate the routes of all unfinished voyages (planned, in transit, "
                + "diverted, held without a route)");
        recalculateAllButton.addActionListener(e -> {
            if (UiKit.confirm(this, RECALCULATE_QUESTION, "Recalculate all")) {
                recalculateAll();
            }
        });
        recalculateProgress.setStringPainted(true);
        recalculateProgress.setVisible(false);
        recalculateProgress.setPreferredSize(new Dimension(180, recalculateProgress.getPreferredSize().height));
        recalculateStatus.setForeground(Theme.TEXT_MUTED);
        bar.add(recalculateAllButton);
        bar.add(recalculateProgress);
        bar.add(recalculateStatus);
        return bar;
    }

    /** The question asked before "Recalculate all". */
    static final String RECALCULATE_QUESTION = "Recalculate the routes of all unfinished voyages? Planned, in-transit "
            + "and diverted voyages get a fresh route; held voyages without a route continue when a route is found. "
            + "Overridden voyages and voyages held with a route are left as they are.";

    /**
     * Recalculates every unfinished voyage in a background worker (NFR-03), shows the progress and then the
     * summary; the list and the map are loaded again. The service decides which voyages and checks the role.
     */
    void recalculateAll() {
        recalculateAllButton.setEnabled(false);
        recalculateProgress.setValue(0);
        recalculateProgress.setString("Starting...");
        recalculateProgress.setVisible(true);
        recalculateStatus.setText("Recalculating routes...");
        new javax.swing.SwingWorker<com.fleetops.service.voyage.RecalculationSummary, int[]>() {
            @Override
            protected com.fleetops.service.voyage.RecalculationSummary doInBackground() {
                return voyages.recalculateUnfinished((done, total) -> publish(new int[] {done, total}));
            }

            @Override
            protected void process(List<int[]> chunks) {
                int[] last = chunks.get(chunks.size() - 1);
                recalculateProgress.setMaximum(Math.max(1, last[1]));
                recalculateProgress.setValue(last[0]);
                recalculateProgress.setString(last[0] + " of " + last[1]);
            }

            @Override
            protected void done() {
                recalculateAllButton.setEnabled(true);
                recalculateProgress.setVisible(false);
                try {
                    com.fleetops.service.voyage.RecalculationSummary summary = get();
                    lastRecalculation = summary;
                    recalculateStatus.setText(summary.recalculated() + " recalculated, " + summary.stillNoRoute().size()
                            + " still no route");
                    list.reload();
                    host.map().refresh();
                    if (showSummaryDialog) {
                        UiKit.info(VoyagePlannerPanel.this, DispatcherText.recalculationSummary(summary));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException e) {
                    recalculateStatus.setText(" ");
                    com.fleetops.ui.common.ErrorDialogs.show(VoyagePlannerPanel.this, e.getCause() == null ? e : e.getCause());
                }
            }
        }.execute();
    }

    /** @return the summary of the last "Recalculate all", or {@code null}, for tests */
    com.fleetops.service.voyage.RecalculationSummary lastRecalculation() {
        return lastRecalculation;
    }

    /** @return the text beside "Recalculate all", for tests */
    String recalculateStatusText() {
        return recalculateStatus.getText();
    }

    /** Leaves out the summary dialog, for tests. */
    void hideSummaryDialogForTest() {
        showSummaryDialog = false;
    }

    private static JPanel withButton(JComponent field, JButton button) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(field, BorderLayout.CENTER);
        row.add(button, BorderLayout.EAST);
        return row;
    }

    @Override
    public void shown() {
        host.showIn(mapSlot, this);
        host.map().setTitle(MAP_TITLE);
        picking = Pick.NONE;
        reloadChoices();
        list.reload();
    }

    private record Choices(List<Vessel> vessels, List<Port> ports) {
    }

    /** Loads the vessels and ports to choose from in the background (FR-23). */
    private void reloadChoices() {
        UiKit.run(this, () -> new Choices(
                vessels.searchVessels(null, null, null).stream().filter(v -> v.getStatus() != VesselStatus.RETIRED).toList(),
                ports.listPorts().stream().filter(Port::isActive).toList()), this::showChoices);
    }

    private void showChoices(Choices choices) {
        Vessel vessel = (Vessel) vesselCombo.getSelectedItem();
        Port destination = (Port) destCombo.getSelectedItem();
        portChoices = choices.ports();
        vesselCombo.setModel(new DefaultComboBoxModel<>(choices.vessels().toArray(new Vessel[0])));
        destCombo.setModel(new DefaultComboBoxModel<>(portChoices.toArray(new Port[0])));
        selectVessel(pendingVesselId != null ? Integer.valueOf(pendingVesselId) : vessel == null ? null : vessel.getVesselId());
        pendingVesselId = null;
        selectPort(destCombo, destination);
        showVessel();
        loadOrigins();
    }

    /**
     * Loads the origins the selected vessel may start from (origin rule, approved extension, narrows FR-23): only
     * its current position at sea (a read-only line), its current position or the port it is at when docked. The
     * service checks the same rule when the voyage is saved.
     */
    private void loadOrigins() {
        Vessel vessel = (Vessel) vesselCombo.getSelectedItem();
        int request = ++originRequest;
        if (vessel == null) {
            showOrigins(null);
            return;
        }
        int vesselId = vessel.getVesselId();
        UiKit.run(this, () -> voyages.originPortOf(vesselId), port -> {
            // A newer vessel choice wins over a slower load.
            if (request == originRequest) {
                showOrigins(port.orElse(null));
            }
        });
    }

    /** Shows the allowed origins: a line "at sea", or the choice of the current position and the port. */
    private void showOrigins(Port at) {
        DefaultComboBoxModel<Object> origins = new DefaultComboBoxModel<>();
        String current = at == null ? AT_SEA : DispatcherText.atPortOrigin(at.getName());
        origins.addElement(current);
        if (at != null) {
            origins.addElement(at);
        }
        originCombo.setModel(origins);
        Port wanted = pendingOrigin;
        pendingOrigin = null;
        if (at != null && wanted != null && wanted.getPortId() == at.getPortId()) {
            originCombo.setSelectedItem(at);
        }
        originLine.setText(current);
        ((java.awt.CardLayout) originRow.getLayout()).show(originRow, at == null ? "line" : "choice");
    }

    private void selectVessel(Integer vesselId) {
        for (int i = 0; vesselId != null && i < vesselCombo.getItemCount(); i++) {
            if (vesselCombo.getItemAt(i).getVesselId() == vesselId) {
                vesselCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private static void selectPort(JComboBox<?> combo, Port port) {
        for (int i = 0; port != null && i < combo.getItemCount(); i++) {
            if (combo.getItemAt(i) instanceof Port p && p.getPortId() == port.getPortId()) {
                combo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void showVessel() {
        Vessel vessel = (Vessel) vesselCombo.getSelectedItem();
        speedValue.setText(vessel == null ? "-" : MapFormat.speed(vessel.getSpeedKnots()));
        fuelValue.setText(vessel == null ? "-" : MapFormat.fuel(vessel.getFuelCurrentT()));
    }

    private void pick(Pick what, String title) {
        picking = what;
        host.map().setMode(MapMode.PICK_POINT);
        host.map().setTitle(title);
        host.map().requestFocusInWindow();
    }

    @Override
    public void pointPicked(GeoPoint point) {
        Pick what = picking;
        picking = Pick.NONE;
        host.map().setMode(MapMode.VIEW);
        host.map().setTitle(MAP_TITLE);
        Port port = DispatcherText.nearestPort(portChoices, point);
        if (port == null || what == Pick.NONE) {
            return;
        }
        selectPort(destCombo, port);
    }

    @Override
    public void vesselSelected(VesselMark vessel) {
        if (vessel != null && editing == null) {
            selectVessel(vessel.vesselId());
            // Select its active voyage in the list; switch to the active voyages only if the list does not show it.
            if (!list.selectVoyageOfVessel(vessel.vesselId()) && vesselHasActiveVoyage(vessel)) {
                list.showVoyageOfVessel(vessel.vesselId());
            }
        }
    }

    /** The map shows a new snapshot: the status and location texts follow it (nothing is loaded). */
    @Override
    public void snapshotLoaded(com.fleetops.service.fleet.MapSnapshot snapshot) {
        list.repaintRows();
        detail.refreshVesselTexts();
    }

    private static boolean vesselHasActiveVoyage(VesselMark vessel) {
        return vessel.voyageStatus() != null;
    }

    /**
     * Plans the voyage in the form, or saves the voyage being edited (FR-23 to FR-25, FR-32). The service
     * checks everything; a voyage without a route is saved too and shows the options (FR-26, FR-27).
     */
    public void onCalculate() {
        Vessel vessel = (Vessel) vesselCombo.getSelectedItem();
        Object origin = originCombo.getSelectedItem();
        Port destination = (Port) destCombo.getSelectedItem();
        String departure = departureField.getText();
        Voyage edited = editing;
        if (vessel == null || destination == null) {
            UiKit.info(this, "Please choose a vessel and a destination port first.");
            return;
        }
        int originId = origin instanceof Port p ? p.getPortId() : 0;
        calculateButton.setEnabled(false);
        Background.run(() -> {
            LocalDateTime time = DispatcherText.parseDeparture(departure);
            return edited == null
                    ? voyages.planVoyage(vessel.getVesselId(), originId, destination.getPortId(), time)
                    : voyages.editVoyage(edited.getVoyageId(), edited.getVersion(), originId, destination.getPortId(), time);
        }, saved -> {
            calculateButton.setEnabled(true);
            if (edited != null) {
                stopEditing();
            }
            voyageChanged(saved);
        }, error -> {
            calculateButton.setEnabled(true);
            if (IncidentText.isStale(error) && edited != null) {
                ErrorDialogs.showMessage(this, IncidentText.staleCopy("voyage"));
                stopEditing();
                list.select(edited.getVoyageId());
            } else {
                ErrorDialogs.show(this, error);
            }
        });
    }

    /** Holds the selected voyage (FR-27). */
    public void onHold() {
        detail.onHold();
    }

    /** Overrides "No route available" for the selected voyage with a written reason (FR-29). */
    public void onOverride() {
        detail.noRoute().onOverride();
    }

    private void voyageSelected(Voyage voyage) {
        detail.show(voyage, voyage == null ? null : routeMessages.get(voyage.getVoyageId()));
        if (voyage != null) {
            // Select the voyage's vessel on the map too; the map does not call back, so there is no loop.
            host.map().selectVessel(voyage.getVessel().getVesselId(), true);
            // Bring the selected voyage and its options into view: its card at the top of the column.
            SwingUtilities.invokeLater(this::scrollToVoyage);
        }
    }

    private void scrollToVoyage() {
        if (SwingUtilities.getAncestorOfClass(JViewport.class, voyageCard) instanceof JViewport viewport
                && viewport.getView() instanceof JComponent view) {
            Point top = SwingUtilities.convertPoint(voyageCard, 0, 0, view);
            view.scrollRectToVisible(new Rectangle(0, top.y, 1, viewport.getHeight()));
        }
    }

    private void voyageChanged(Voyage voyage) {
        if (voyage.getRouteMessage() != null) {
            routeMessages.put(voyage.getVoyageId(), voyage.getRouteMessage());
        } else {
            routeMessages.remove(voyage.getVoyageId());
        }
        list.select(voyage.getVoyageId());
        host.map().refresh();
    }

    private void startEditing(Voyage voyage) {
        editing = voyage;
        formTitle.setText("Edit Voyage V-" + voyage.getVoyageId());
        calculateButton.setText("Save changes");
        stopEditButton.setVisible(true);
        // The origins of the vessel load in the background; the voyage's origin port is selected if it is still
        // allowed (the vessel is at it), otherwise the current position.
        pendingOrigin = voyage.getOrigin();
        selectVessel(voyage.getVessel().getVesselId());
        vesselCombo.setEnabled(false);
        loadOrigins();
        selectPort(destCombo, voyage.getDestination());
        departureField.setText(DispatcherText.departure(voyage.getDepartureTime()));
    }

    private void stopEditing() {
        editing = null;
        formTitle.setText("Plan Voyage");
        calculateButton.setText("Calculate Route");
        stopEditButton.setVisible(false);
        vesselCombo.setEnabled(true);
    }

    /**
     * Opens the voyages of a vessel: selects it in the form and its active voyage in the list.
     *
     * @param vesselId the vessel
     */
    public void openVessel(int vesselId) {
        pendingVesselId = vesselId;
        selectVessel(vesselId);
        list.showVoyageOfVessel(vesselId);
    }

    /**
     * Opens a voyage in the list and shows its details and options.
     *
     * @param voyageId the voyage
     */
    public void openVoyage(int voyageId) {
        list.showActive();
        list.select(voyageId);
    }

    /** Shows the voyages that are held or have no route, for a recalculation (FR-73). */
    public void showHeldAndBlocked() {
        list.showHeldAndBlocked();
    }

    /**
     * Starts editing a voyage as its Edit button does, for tests.
     *
     * @param voyage the voyage
     */
    void startEditingForTest(Voyage voyage) {
        startEditing(voyage);
    }

    /** Lets the next click on the map choose the destination, for tests. */
    void startPickingDestination() {
        pickDestButton.doClick();
    }

    /** @return the read-only origin line shown for a vessel at sea, for tests */
    JLabel originLine() {
        return originLine;
    }

    /** @return whether the origin is shown as the read-only line (vessel at sea), for tests */
    boolean originIsReadOnly() {
        return originLine.isVisible();
    }

    /** @return the splitter between the plan form and the map, for tests */
    JSplitPane formMapSplit() {
        return formMapSplit;
    }

    /** @return the splitter between the map and the voyage list, for tests */
    JSplitPane mapListSplit() {
        return mapListSplit;
    }

    /** @return the voyage list, for tests */
    VoyageListPanel voyageList() {
        return list;
    }

    /** @return the selected voyage's panel, for tests */
    VoyageDetailPanel detail() {
        return detail;
    }

    /** @return the vessel choice, for tests */
    JComboBox<Vessel> vesselCombo() {
        return vesselCombo;
    }

    /** @return the origin choice, for tests */
    JComboBox<Object> originCombo() {
        return originCombo;
    }

    /** @return the destination choice, for tests */
    JComboBox<Port> destCombo() {
        return destCombo;
    }

    /** @return the departure field, for tests */
    JTextField departureField() {
        return departureField;
    }

    /** Shows vessels and ports by name. */
    private static final class Renderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> jList, Object value, int index, boolean selected,
                boolean focus) {
            Object text = value instanceof Vessel v ? DispatcherText.vesselChoice(v)
                    : value instanceof Port p ? p.getName() : value;
            return super.getListCellRendererComponent(jList, text, index, selected, focus);
        }
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(LEFT_WIDTH + 300, 400);
    }
}
