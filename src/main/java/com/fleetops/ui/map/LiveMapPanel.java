package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MarkerRules;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.ErrorMessages;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.PortClusterLayout.Cluster;
import com.fleetops.ui.map.LabelLayout.Candidate;
import com.fleetops.ui.map.OverlayState.Overlay;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.ToolTipManager;

/** The live map, drawn with Java2D from stored data only (FR-53 to FR-55, NFR-26). */
public class LiveMapPanel extends JPanel implements FleetEventListener {

    public static final int REFRESH_DELAY_MS = 150;
    public static final String DEFAULT_TITLE = "Live fleet map";
    public static final String NO_DATA_MESSAGE =
            "No navigable water has been imported yet. An Administrator can import the fleet file.";

    private static final long serialVersionUID = 1L;
    private static final Set<FleetEventType> MAP_EVENTS = EnumSet.of(FleetEventType.VESSEL_MOVED,
            FleetEventType.VOYAGE_CHANGED, FleetEventType.ALERT_RAISED, FleetEventType.ZONE_CHANGED,
            FleetEventType.INCIDENT_REPORTED, FleetEventType.PORT_CHANGED);
    private static final double CLICK_TOLERANCE_PX = 12;
    private static final int DRAG_THRESHOLD_PX = 4;
    private static final double WHEEL_ZOOM = 1.25;
    private static final int FIT_MARGIN_PX = 40;
    private static final int HEADER_HEIGHT = 46;
    private static final double SCALE_BAR_PX = 130;

    public static final double RING_MAX_BAR_NM = 1.0;

    private final transient MapDataSource source;
    private final transient FleetEventPublisher publisher;
    private final transient MapViewport viewport = new MapViewport();
    private final transient List<MapListener> listeners = new CopyOnWriteArrayList<>();
    private final Timer refreshTimer;
    private final JLabel titleLabel = new JLabel();
    private JPanel toolbar;
    private final transient OverlayState overlays = new OverlayState();
    private final transient MeasureModel measure = new MeasureModel();
    private final javax.swing.JToggleButton measureButton = new javax.swing.JToggleButton("Measure");
    private boolean pressOnOverlay;

    private transient MapSnapshot snapshot = MapSnapshot.empty();
    private transient List<MapLabel> placeLabels = List.of();
    private transient MapMode mode = MapMode.VIEW;
    private Integer selectedVesselId;
    private Integer selectedPortId;
    private Integer selectedZoneId;
    private boolean placeSelection;
    private final transient List<GeoPoint> draft = new ArrayList<>();
    private boolean draftClosed;
    private transient GeoPoint picked;
    private transient GeoPoint cursor;
    private String message;
    private String title = DEFAULT_TITLE;
    private boolean fitted;
    private boolean loading;
    private boolean reloadPending;
    private boolean subscribed;
    private transient Runnable afterApply = () -> { };

    private transient BufferedImage background;
    private long backgroundVersion = -1;
    private double backgroundScale;
    private boolean backgroundStale = true;
    private int backgroundBuilds;
    private long layoutVersion = -1;
    private transient List<Candidate<String>> staticNames = List.of();
    private transient List<Candidate<String>> portNames = List.of();
    private transient PortClusters.Placement placement = new PortClusters.Placement(List.of(), Map.of());
    private transient MapSnapshot placementFor;
    private transient Integer openListPortId;
    private final PortVesselList portList = new PortVesselList(this::selectFromList, this::closeList, this::zoomToOpenPort);
    private final JPanel listHost = new JPanel(null);
    private transient List<ZoneName> zoneNames = List.of();
    private transient List<Box> zoneLabelBoxes = List.of();
    private transient Map<Integer, Candidate<String>> vesselNames = Map.of();

    private transient Point pressPoint;
    private transient Point lastDrag;
    private boolean dragging;

    /** Creates the map. */
    public LiveMapPanel(MapDataSource source, FleetEventPublisher publisher) {
        super(new BorderLayout());
        this.source = Objects.requireNonNull(source, "source");
        this.publisher = publisher;
        this.refreshTimer = new Timer(REFRESH_DELAY_MS, e -> load());
        refreshTimer.setRepeats(false);
        setOpaque(true);
        setBackground(MapStyle.LAND);
        setFocusable(true);
        setPreferredSize(new Dimension(800, 600));
        add(header(), BorderLayout.NORTH);
        listHost.setOpaque(false);
        portList.setVisible(false);
        listHost.add(portList);
        add(listHost, BorderLayout.CENTER);
        installMouse();
        installKeys();
        ToolTipManager.sharedInstance().registerComponent(this);
        updateTitle();
    }

    /** Sets what a click does. */
    public void setMode(MapMode newMode) {
        Objects.requireNonNull(newMode, "newMode");
        if (newMode == mode) {
            return;
        }
        if (mode == MapMode.MEASURE) {
            measure.clear();
        }
        mode = newMode;
        measureButton.setSelected(mode == MapMode.MEASURE);
        picked = null;
        boolean hadDraft = !draft.isEmpty();
        draft.clear();
        draftClosed = false;
        if (hadDraft) {
            listeners.forEach(l -> l.polygonChanged(List.of()));
        }
        setCursor(mode == MapMode.VIEW ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        repaint();
    }

    /** Offers the Measure toggle in the toolbar (approved extension, UI only). */
    public void setMeasureEnabled(boolean enabled) {
        measureButton.setVisible(enabled);
        if (!enabled && mode == MapMode.MEASURE) {
            setMode(MapMode.VIEW);
        }
    }

    /** Returns the points and distances being measured, for the screens and tests. */
    public MeasureModel getMeasure() {
        return measure;
    }

    /** Returns what a click does now. */
    public MapMode getMode() {
        return mode;
    }

    /** Sets the title shown in the header, before the vessel and port counts. */
    public void setTitle(String newTitle) {
        title = Objects.requireNonNull(newTitle, "newTitle");
        updateTitle();
    }

    /** Adds a listener for selections, picked points and drawn polygons. */
    public void addMapListener(MapListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    /** Removes a listener; does nothing if it was not added. */
    public void removeMapListener(MapListener listener) {
        listeners.remove(listener);
    }

    /** Reloads the map soon, in the background. */
    public void refresh() {
        if (!refreshTimer.isRunning()) {
            refreshTimer.start();
        }
    }

    /** Shows the whole navigable water (or, without water, everything there is) with a margin. */
    public void fitToWater() {
        viewport.setSize(getWidth(), getHeight());
        MapViewport.Bounds bounds = dataBounds();
        if (bounds != null) {
            viewport.fitTo(bounds, FIT_MARGIN_PX);
            fitted = true;
        }
        repaint();
    }

    /** Zooms to fit the given points. */
    public boolean fitTo(java.util.Collection<GeoPoint> points) {
        MapViewport.Bounds bounds = MapViewport.Bounds.of(points);
        if (bounds == null || getWidth() <= 1 || getHeight() <= 1) {
            return false;
        }
        viewport.setSize(getWidth(), getHeight());
        viewport.fitTo(bounds, FIT_MARGIN_PX);
        fitted = true;
        repaint();
        return true;
    }

    /** Returns what the map shows now. */
    public MapSnapshot getSnapshot() {
        return snapshot;
    }

    /** Returns the selected vessel, or null if none is selected. */
    public VesselMark getSelectedVessel() {
        return selectedVesselId == null ? null : snapshot.vessel(selectedVesselId);
    }

    /** Selects a vessel, optionally centring the map on it. */
    public boolean selectVessel(int vesselId, boolean centre) {
        VesselMark vessel = snapshot.vessel(vesselId);
        if (vessel == null) {
            return false;
        }
        if (centre) {
            viewport.setSize(getWidth(), getHeight());
            viewport.centreOn(vessel.position());
        }
        if (!Objects.equals(selectedVesselId, vesselId)) {
            selectedVesselId = vesselId;
            selectionChanged();
        }
        repaint();
        return true;
    }

    /** Highlights a port and centres the map on it. */
    public boolean selectPort(int portId) {
        PortMark port = portById(portId);
        if (port == null) {
            return false;
        }
        viewport.setSize(getWidth(), getHeight());
        viewport.centreOn(port.location());
        highlight(portId, null);
        return true;
    }

    /** Highlights a restricted area and zooms to fit it. */
    public boolean selectZone(int areaId) {
        ZoneShape zone = zoneById(areaId);
        if (zone == null) {
            return false;
        }
        viewport.setSize(getWidth(), getHeight());
        viewport.fitTo(MapViewport.Bounds.of(zone.corners()), FIT_MARGIN_PX);
        if (viewport.getScale() > ZONE_FIT_MAX_SCALE) {
            viewport.zoom(ZONE_FIT_MAX_SCALE / viewport.getScale());
        }
        fitted = true;
        highlight(null, areaId);
        return true;
    }

    public static final double ZONE_FIT_MAX_SCALE = 1500;

    /** Removes the highlight of a port or restricted area, if there is one. */
    public void clearPlaceSelection() {
        highlight(null, null);
    }

    /** Returns the highlighted port's id, or null. */
    public Integer getSelectedPortId() {
        return selectedPortId;
    }

    /** Returns the highlighted restricted area's id, or null. */
    public Integer getSelectedZoneId() {
        return selectedZoneId;
    }

    /** Enables highlighting ports and areas by clicking them. */
    public void setPlaceSelectionEnabled(boolean enabled) {
        placeSelection = enabled;
    }

    private void highlight(Integer portId, Integer zoneId) {
        boolean portChanged = !Objects.equals(selectedPortId, portId);
        selectedPortId = portId;
        selectedZoneId = zoneId;
        if (portChanged) {
            layoutVersion = -1;
        }
        repaint();
    }

    private PortMark portById(int portId) {
        return snapshot.ports().stream().filter(p -> p.portId() == portId).findFirst().orElse(null);
    }

    private ZoneShape zoneById(int areaId) {
        List<ZoneShape> all = new ArrayList<>(snapshot.zones());
        all.addAll(snapshot.inactiveZones());
        return all.stream().filter(z -> z.areaId() == areaId).findFirst().orElse(null);
    }

    /** Returns the corners of the polygon being drawn, possibly empty. */
    public List<GeoPoint> getDraftPolygon() {
        return List.copyOf(draft);
    }

    /** Returns whether the polygon being drawn was closed with a double click. */
    public boolean isDraftClosed() {
        return draftClosed;
    }

    /** Shows an existing polygon for editing, for example a restricted area being changed (FR-18). */
    public void setDraftPolygon(List<GeoPoint> corners, boolean closed) {
        draft.clear();
        draft.addAll(corners);
        draftClosed = closed && draft.size() >= 3;
        repaint();
    }

    /** Clears the polygon being drawn. */
    public void clearDraft() {
        draft.clear();
        draftClosed = false;
        listeners.forEach(l -> l.polygonChanged(List.of()));
        repaint();
    }

    /** Returns the picked position, or null. */
    public GeoPoint getPickedPoint() {
        return picked;
    }

    /** Clears the picked position. */
    public void clearPickedPoint() {
        picked = null;
        repaint();
    }

    /** Returns the geographic position under a point of this panel. */
    public GeoPoint toGeoPoint(Point point) {
        viewport.setSize(getWidth(), getHeight());
        return viewport.toGeo(point.getX(), point.getY());
    }

    @Override
    public void onEvent(FleetEvent fleetEvent) {
        if (fleetEvent != null && MAP_EVENTS.contains(fleetEvent.getType())) {
            SwingUtilities.invokeLater(this::refresh);
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (publisher != null && !subscribed) {
            publisher.subscribe(this);
            subscribed = true;
        }
        refresh();
    }

    @Override
    public void removeNotify() {
        if (publisher != null && subscribed) {
            publisher.unsubscribe(this);
            subscribed = false;
        }
        refreshTimer.stop();
        super.removeNotify();
    }

    private record Loaded(MapSnapshot snapshot, List<MapLabel> labels) {
    }

    private void load() {
        if (loading) {
            reloadPending = true;
            return;
        }
        loading = true;
        new SwingWorker<Loaded, Void>() {
            @Override
            protected Loaded doInBackground() {
                List<MapLabel> labels = MapLabels.bundled();
                return new Loaded(Objects.requireNonNull(source.load(), "snapshot"), labels);
            }

            @Override
            protected void done() {
                loading = false;
                try {
                    Loaded result = get();
                    apply(result.snapshot(), result.labels());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    ErrorDialogs.logIfUnexpected(cause);
                    showMessage("The map could not be loaded. " + ErrorMessages.messageFor(cause));
                }
                afterApply.run();
                if (reloadPending) {
                    reloadPending = false;
                    load();
                }
            }
        }.execute();
    }

    void apply(MapSnapshot next, List<MapLabel> labels) {
        viewport.setSize(getWidth(), getHeight());
        if (getWidth() > 1 && layoutVersion != viewport.version()) {
            ensureLayout();
        }
        PortClusters.Placement placementBefore = placement;
        MapSnapshot before = snapshot;
        MapSnapshotDiff diff = MapSnapshotDiff.between(before, next);
        boolean labelsChanged = !labels.equals(placeLabels);
        String newMessage = next.water().isEmpty() && next.vessels().isEmpty() && next.ports().isEmpty()
                ? NO_DATA_MESSAGE : null;
        boolean messageChanged = !Objects.equals(message, newMessage);
        boolean portsOccupiedChanged = !occupiedPorts(before).equals(occupiedPorts(next));
        snapshot = next;
        placeLabels = labels;
        message = newMessage;
        updateTitle();

        if (selectedPortId != null && portById(selectedPortId) == null) {
            selectedPortId = null;
        }
        if (selectedZoneId != null && zoneById(selectedZoneId) == null) {
            selectedZoneId = null;
        }
        boolean selectionLost = selectedVesselId != null && next.vessel(selectedVesselId) == null;
        if (selectionLost) {
            selectedVesselId = null;
            listeners.forEach(l -> l.vesselSelected(null));
        }
        if (!fitted && dataBounds() != null && getWidth() > 1) {
            fitToWater();
        } else if (diff.backgroundChanged() || labelsChanged || messageChanged || selectionLost || portsOccupiedChanged) {
            backgroundStale = true;
            layoutVersion = -1;
            repaint();
        } else if (!diff.changedVessels().isEmpty()) {
            PortClusters.Placement after = computePlacement();
            if (samePlacement(placementBefore, after)) {
                // Recompute the placement, so moved vessels are drawn at their new positions.
                setPlacement(after);
                repaintVessels(before, diff.changedVessels());
            } else {
                layoutVersion = -1;
                repaint();
            }
        }
        refreshList();
        listeners.forEach(l -> l.snapshotLoaded(next));
    }

    private void repaintVessels(MapSnapshot before, Set<Integer> changed) {
        Map<Integer, Candidate<String>> oldNames = vesselNames;
        layoutVesselNames();
        for (int id : changed) {
            repaintVesselAt(before.vessel(id));
            repaintVesselAt(snapshot.vessel(id));
        }
        Set<Integer> ids = new HashSet<>(oldNames.keySet());
        ids.addAll(vesselNames.keySet());
        for (int id : ids) {
            Candidate<String> was = oldNames.get(id);
            Candidate<String> now = vesselNames.get(id);
            if (!Objects.equals(was, now)) {
                repaintBox(was == null ? null : was.box());
                repaintBox(now == null ? null : now.box());
            }
        }
        if (selectedVesselId != null && changed.contains(selectedVesselId)) {
            repaint(toRectangle(cardBox(before.vessel(selectedVesselId))));
            repaint(toRectangle(cardBox(snapshot.vessel(selectedVesselId))));
        }
    }

    private void repaintVesselAt(VesselMark vessel) {
        if (vessel != null) {
            double x = viewport.screenX(vessel.position().lng());
            double y = viewport.screenY(vessel.position().lat());
            repaintBox(Box.centred(x, y, 2 * MapPainter.VESSEL_REPAINT_HALF, 2 * MapPainter.VESSEL_REPAINT_HALF));
        }
    }

    private void repaintBox(Box box) {
        if (box != null) {
            repaint(toRectangle(box.grow(LabelLayout.PADDING)));
        }
    }

    private void showMessage(String text) {
        message = text;
        backgroundStale = true;
        repaint();
    }

    String message() {
        return message;
    }

    int backgroundBuilds() {
        return backgroundBuilds;
    }

    void setAfterApply(Runnable hook) {
        afterApply = hook == null ? () -> { } : hook;
    }

    MapViewport viewport() {
        return viewport;
    }

    @Override
    public void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            viewport.setSize(getWidth(), getHeight());
            if (!fitted && dataBounds() != null && getWidth() > 1) {
                MapViewport.Bounds bounds = dataBounds();
                viewport.fitTo(bounds, FIT_MARGIN_PX);
                fitted = true;
            }
            ensureLayout();
            ensureBackground(g2);
            g2.drawImage(background, 0, 0, getWidth(), getHeight(), null);
            MapPainter.smooth(g2);
            paintOverlay(g2);
        } finally {
            g2.dispose();
        }
    }

    private void paintOverlay(Graphics2D g) {
        ensurePlacement();
        VesselMark selected = getSelectedVessel();
        if (selected != null) {
            RouteLine route = snapshot.routeOf(selected.vesselId());
            PortMark destination = selected.destinationPortId() == null ? null
                    : snapshot.ports().stream().filter(p -> p.portId() == selected.destinationPortId()).findFirst()
                            .orElse(null);
            MapPainter.paintSelectedRoute(g, viewport, route, destination);
        }
        // Draw order matters: ports go above zones and routes but below vessels.
        ZoneShape zone = selectedZoneId == null ? null : zoneById(selectedZoneId);
        if (zone != null) {
            MapPainter.paintZoneHighlight(g, viewport, zone, snapshot.zones().contains(zone));
        }
        placement.clusters().forEach(c -> MapPainter.paintClusterLines(g, c));
        MapPainter.paintPorts(g, viewport, snapshot.ports());
        PortMark port = selectedPortId == null ? null : portById(selectedPortId);
        if (port != null) {
            MapPainter.paintPortHighlight(g, viewport.screenX(port.location().lng()), viewport.screenY(port.location().lat()));
        }
        MapPainter.paintNames(g, portNames);
        for (VesselMark vessel : snapshot.vessels()) {
            double[] at = placement.positions().get(vessel.vesselId());
            if (at != null && (selected == null || vessel.vesselId() != selected.vesselId())) {
                MapPainter.paintVesselAt(g, at[0], at[1], vessel, false);
            }
        }
        if (selected != null) {
            double[] at = placement.positions().get(selected.vesselId());
            if (at != null) {
                MapPainter.paintVesselAt(g, at[0], at[1], selected, true);
            }
        }
        paintClusterChips(g);
        MapPainter.paintNames(g, new ArrayList<>(vesselNames.values()));
        MapPainter.paintDraft(g, viewport, draft, draftClosed, draft.size() < 3 || new ZoneEditModel(draft).isValid());
        if (mode == MapMode.MEASURE) {
            MapPainter.paintMeasureLine(g, viewport, measure);
        }
        if (picked != null) {
            MapPainter.paintPicked(g, viewport, picked);
        }
        double right = scaleRight(selected);
        MapPainter.paintScaleBar(g, viewport, right - MapPainter.MARGIN - 8.0, getHeight() - 22.0, SCALE_BAR_PX);
        MapPainter.paintCompass(g, right - 36.0, getHeight() - 92.0);
        if (overlays.isOpen(Overlay.LEGEND)) {
            MapPainter.paintLegend(g, legendBox(), legendItems());
        } else if (overlays.isCollapsed(Overlay.LEGEND)) {
            MapPainter.paintChip(g, legendBox(), Overlay.LEGEND.label());
        }
        if (overlays.isOpen(Overlay.READOUT) && cursor != null) {
            MapPainter.paintReadout(g, readoutBox(), MapFormat.position(cursor));
        } else if (overlays.isCollapsed(Overlay.READOUT)) {
            MapPainter.paintChip(g, readoutBox(), Overlay.READOUT.label());
        }
        if (selected != null && cardShownOpen(selected)) {
            MapPainter.paintCard(g, cardBox(selected), selected);
        } else if (selected != null && !overlays.isHidden()) {
            MapPainter.paintChip(g, cardBox(selected), cardChipName(selected));
        }
        if (mode == MapMode.MEASURE && overlays.isOpen(Overlay.MEASURE)) {
            MapPainter.paintMeasurePanel(g, measureBox(), measure);
        } else if (mode == MapMode.MEASURE && overlays.isCollapsed(Overlay.MEASURE)) {
            MapPainter.paintChip(g, measureBox(), Overlay.MEASURE.label());
        }
        if (message != null) {
            MapPainter.paintMessage(g, getWidth(), getHeight(), message);
        }
    }

    private void paintClusterChips(Graphics2D g) {
        for (PortClusters.PortCluster cluster : placement.clusters()) {
            Cluster layout = cluster.layout();
            if (layout.overflowChip() != null) {
                MapPainter.paintOverflowChip(g, layout.overflowChip(), layout.hidden(),
                        Objects.equals(openListPortId, cluster.port().portId()));
            }
            if (layout.collapsed()) {
                Color border = MapStyle.vessel(MarkerRules.mostUrgent(
                        cluster.vessels().stream().map(VesselMark::state).toList()));
                boolean selected = selectedVesselId != null
                        && cluster.vessels().stream().anyMatch(v -> v.vesselId() == selectedVesselId);
                MapPainter.paintPortChip(g, layout.portChip(), cluster.vessels().size(), border, selected);
            }
        }
    }

    private void ensureBackground(Graphics2D target) {
        AffineTransform t = target.getTransform();
        double scale = Math.max(1, Math.max(t.getScaleX(), t.getScaleY()));
        int w = (int) Math.ceil(getWidth() * scale);
        int h = (int) Math.ceil(getHeight() * scale);
        if (!backgroundStale && background != null && backgroundVersion == viewport.version()
                && backgroundScale == scale && background.getWidth() == w && background.getHeight() == h) {
            return;
        }
        background = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = background.createGraphics();
        try {
            g.scale(scale, scale);
            MapPainter.smooth(g);
            MapPainter.paintLand(g, getWidth(), getHeight());
            MapPainter.paintGrid(g, viewport);
            MapPainter.paintWater(g, viewport, snapshot.water());
            MapPainter.paintInactiveZones(g, viewport, snapshot.inactiveZones());
            MapPainter.paintZones(g, viewport, snapshot.zones());
            MapPainter.paintRoutes(g, viewport, snapshot.routes());
            zoneNames.forEach(n -> MapPainter.paintZoneName(g, n.label(), n.zone().name(), n.color()));
            MapPainter.paintNames(g, staticNames);
        } finally {
            g.dispose();
        }
        backgroundVersion = viewport.version();
        backgroundBuilds++;
        backgroundScale = scale;
        backgroundStale = false;
    }

    private void ensureLayout() {
        if (layoutVersion == viewport.version()) {
            return;
        }
        layoutStaticNames();
        layoutVesselNames();
        layoutVersion = viewport.version();
        backgroundStale = true;
        refreshList();
    }

    private void layoutStaticNames() {
        List<Candidate<String>> candidates = new ArrayList<>();
        for (MapLabel label : placeLabels) {
            String text = MapPainter.textFor(label.kind(), label.text());
            FontMetrics fm = getFontMetrics(MapPainter.fontFor(label.kind()));
            candidates.add(new Candidate<>(text, label.kind(), MapPainter.nameBox(fm, label.kind(), text,
                    viewport.screenX(label.position().lng()), viewport.screenY(label.position().lat())), false));
        }
        FontMetrics portFm = getFontMetrics(MapPainter.PORT_FONT);
        List<Box> obstacles = reservedBoxes();
        zoneNames = layoutZoneNames();
        zoneLabelBoxes = zoneNames.stream().map(n -> n.label().box()).toList();
        obstacles.addAll(zoneLabelBoxes);
        setPlacement(computePlacement());
        double half = MapPainter.VESSEL_OBSTACLE_HALF;
        for (double[] at : placement.positions().values()) {
            obstacles.add(Box.centred(at[0], at[1], 2 * half, 2 * half));
        }
        for (PortClusters.PortCluster cluster : placement.clusters()) {
            Cluster layout = cluster.layout();
            if (layout.overflowChip() != null) {
                obstacles.add(layout.overflowChip());
            }
            if (layout.portChip() != null) {
                obstacles.add(layout.portChip());
            }
        }
        List<Box> squares = new ArrayList<>();
        List<LabelLayout.Alternatives<String>> ports = new ArrayList<>();
        int selectedPort = -1;
        for (PortMark port : snapshot.ports()) {
            if (Objects.equals(selectedPortId, port.portId())) {
                selectedPort = ports.size();
            }
            double x = viewport.screenX(port.location().lng());
            double y = viewport.screenY(port.location().lat());
            squares.add(Box.centred(x, y, MapPainter.PORT_SQUARE, MapPainter.PORT_SQUARE));
            PortClusters.PortCluster cluster = placement.cluster(port.portId());
            double ring = cluster != null && cluster.layout().ring() ? PortClusterLayout.RADIUS_PX : 0;
            ports.add(new LabelLayout.Alternatives<>(port.name(), MapLabel.Kind.PORT,
                    MapPainter.portNameOptions(portFm, port.name(), x, y, false, ring)));
        }
        List<Box> portObstacles = new ArrayList<>(obstacles);
        portObstacles.addAll(squares);
        portNames = placePortNames(ports, portObstacles, selectedPort);
        obstacles.addAll(squares);
        portNames.forEach(n -> obstacles.add(n.box()));
        staticNames = LabelLayout.choose(candidates, obstacles, viewport.getScale(), screenBox());
    }

    private List<Candidate<String>> placePortNames(List<LabelLayout.Alternatives<String>> ports, List<Box> obstacles,
            int selected) {
        if (!declutteredPortNames()) {
            return LabelLayout.placeAlways(ports, obstacles, screenBox());
        }
        if (selected < 0) {
            return LabelLayout.placeIfFree(ports, obstacles, screenBox());
        }
        List<Candidate<String>> names = new ArrayList<>(
                LabelLayout.placeAlways(List.of(ports.get(selected)), obstacles, screenBox()));
        List<Box> taken = new ArrayList<>(obstacles);
        taken.add(names.get(0).box().grow(LabelLayout.PADDING));
        List<LabelLayout.Alternatives<String>> others = new ArrayList<>(ports);
        others.remove(selected);
        names.addAll(LabelLayout.placeIfFree(others, taken, screenBox()));
        return names;
    }

    boolean declutteredPortNames() {
        return LabelLayout.declutterPortNames(viewport.scaleBarNm(SCALE_BAR_PX));
    }

    private void setPlacement(PortClusters.Placement next) {
        placement = next;
        placementFor = snapshot;
    }

    private void ensurePlacement() {
        if (placementFor != snapshot) {
            setPlacement(computePlacement());
        }
    }

    boolean placementIsCurrent() {
        return placementFor == snapshot;
    }

    private PortClusters.Placement computePlacement() {
        FontMetrics fm = getFontMetrics(MapPainter.BOX_BOLD_FONT);
        List<Box> obstacles = reservedBoxes();
        obstacles.addAll(zoneLabelBoxes);
        return PortClusters.place(snapshot, viewport, selectedVesselId, screenBox(), obstacles, ringMode(),
                MapPainter.overflowChipSize(fm, 999), count -> MapPainter.portChipSize(fm, count));
    }

    boolean ringMode() {
        return viewport.scaleBarNm(SCALE_BAR_PX) <= RING_MAX_BAR_NM;
    }

    private static double ringScale() {
        double scale = SCALE_BAR_PX * MapViewport.NM_PER_DEGREE / (2 * RING_MAX_BAR_NM) * 1.05;
        return Math.min(MapViewport.MAX_SCALE, scale);
    }

    /** Zooms in on a port until its vessels stand on a ring. */
    public boolean zoomToPort(int portId) {
        PortMark port = snapshot.ports().stream().filter(p -> p.portId() == portId).findFirst().orElse(null);
        if (port == null) {
            return false;
        }
        viewport.setSize(getWidth(), getHeight());
        if (viewport.getScale() < ringScale()) {
            viewport.zoom(ringScale() / viewport.getScale());
        }
        viewport.centreOn(port.location());
        repaint();
        return true;
    }

    private void zoomToOpenPort() {
        if (openListPortId != null) {
            zoomToPort(openListPortId);
        }
    }

    private static boolean samePlacement(PortClusters.Placement a, PortClusters.Placement b) {
        return a.clusters().equals(b.clusters());
    }

    private void selectionChanged() {
        PortClusters.Placement next = computePlacement();
        if (samePlacement(placement, next)) {
            layoutVesselNames();
        } else {
            layoutVersion = -1;
        }
        refreshList();
        repaint();
    }

    private void layoutVesselNames() {
        FontMetrics fm = getFontMetrics(MapPainter.VESSEL_FONT);
        List<Box> obstacles = reservedBoxes();
        obstacles.addAll(zoneLabelBoxes);
        staticNames.forEach(n -> obstacles.add(n.box()));
        portNames.forEach(n -> obstacles.add(n.box()));
        List<Candidate<String>> candidates = new ArrayList<>();
        Map<Candidate<String>, Integer> idOf = new IdentityHashMap<>();
        Set<Integer> unnamed = new HashSet<>();
        Set<Integer> noName = new HashSet<>();
        for (PortClusters.PortCluster cluster : placement.clusters()) {
            for (PortClusterLayout.Slot slot : cluster.layout().slots()) {
                if (!slot.named()) {
                    unnamed.add(slot.vesselId());
                }
            }
            if (cluster.layout().collapsed()) {
                cluster.vessels().forEach(v -> {
                    unnamed.add(v.vesselId());
                    noName.add(v.vesselId());
                });
            }
        }
        for (VesselMark vessel : snapshot.vessels()) {
            double[] at = placement.positions().get(vessel.vesselId());
            if (at == null) {
                continue;
            }
            double x = at[0];
            double y = at[1];
            double half = MapPainter.VESSEL_OBSTACLE_HALF;
            obstacles.add(Box.centred(x, y, 2 * half, 2 * half));
            boolean selected = Objects.equals(selectedVesselId, vessel.vesselId());
            if (noName.contains(vessel.vesselId()) || (unnamed.contains(vessel.vesselId()) && !selected)) {
                continue;
            }
            String text = vessel.code() == null || vessel.code().isBlank() ? vessel.name() : vessel.code();
            Candidate<String> candidate = new Candidate<>(text, MapLabel.Kind.VESSEL,
                    MapPainter.nameBox(fm, MapLabel.Kind.VESSEL, text, x, y), selected);
            candidates.add(candidate);
            idOf.put(candidate, vessel.vesselId());
        }
        Map<Integer, Candidate<String>> chosen = new HashMap<>();
        for (Candidate<String> c : LabelLayout.choose(candidates, obstacles, viewport.getScale(), screenBox())) {
            chosen.put(idOf.get(c), c);
        }
        vesselNames = chosen;
    }

    private static Set<Integer> occupiedPorts(MapSnapshot data) {
        Set<Integer> ids = new HashSet<>();
        for (VesselMark vessel : data.vessels()) {
            if (vessel.atPort() != null) {
                ids.add(vessel.atPort().portId());
            }
        }
        return ids;
    }

    record ZoneName(ZoneShape zone, java.awt.Color color, ZoneLabelLayout.Label label) {
    }

    PortClusters.Placement placement() {
        return placement;
    }

    Integer openListPortId() {
        return openListPortId;
    }

    PortVesselList portList() {
        return portList;
    }

    List<ZoneName> zoneNames() {
        ensureLayout();
        return zoneNames;
    }

    List<String> portNameTexts() {
        return portNames.stream().map(Candidate::key).toList();
    }

    List<Box> portNameBoxes() {
        return portNames.stream().map(Candidate::box).toList();
    }

    Rectangle2D legendBoxForTest() {
        return legendBox();
    }

    Rectangle2D readoutBoxForTest() {
        return readoutBox();
    }

    Box scaleAndArrowBox() {
        return new Box(scaleAreaLeft(), getHeight() - 120.0, getWidth() - scaleAreaLeft(), 120);
    }

    private List<ZoneName> layoutZoneNames() {
        if (!overlays.isOpen(Overlay.ZONE_LABELS) || !ZoneLabelLayout.showNames(viewport.scaleBarNm(SCALE_BAR_PX))) {
            return List.of();
        }
        Box area = new Box(0, HEADER_HEIGHT, getWidth(), Math.max(0, getHeight() - HEADER_HEIGHT));
        FontMetrics fm = getFontMetrics(MapPainter.zoneFont(ZONE_MEASURE_POINTS));
        List<ZoneName> names = new ArrayList<>();
        List<ZoneShape> all = new ArrayList<>(snapshot.zones());
        all.addAll(snapshot.inactiveZones());
        for (ZoneShape zone : all) {
            List<double[]> corners = new ArrayList<>();
            for (GeoPoint p : zone.corners()) {
                corners.add(new double[] {viewport.screenX(p.lng()), viewport.screenY(p.lat())});
            }
            double widthPerPoint = fm.stringWidth(zone.name()) / (double) ZONE_MEASURE_POINTS;
            double heightPerPoint = (fm.getAscent() + fm.getDescent()) / (double) ZONE_MEASURE_POINTS;
            boolean active = snapshot.zones().contains(zone);
            ZoneLabelLayout.placeOrCentre(corners, widthPerPoint, heightPerPoint, area).ifPresent(label -> names.add(
                    new ZoneName(zone, active ? MapStyle.ZONE_EDGE : MapStyle.INACTIVE_ZONE, label)));
        }
        return names;
    }

    private static final int ZONE_MEASURE_POINTS = 20;

    private List<Box> reservedBoxes() {
        List<Box> boxes = new ArrayList<>();
        boxes.add(new Box(0, 0, getWidth(), HEADER_HEIGHT));
        boxes.add(new Box(getWidth() - 170.0, getHeight() - 120.0, 170, 120));
        if (!overlays.isHidden()) {
            Rectangle2D legend = legendBox();
            boxes.add(new Box(legend.getX(), legend.getY(), legend.getWidth(), legend.getHeight()));
            Rectangle2D readout = readoutBox();
            boxes.add(new Box(readout.getX(), readout.getY(), readout.getWidth(), readout.getHeight()));
        }
        for (Rectangle2D r : topLeftStack()) {
            boxes.add(new Box(r.getX(), r.getY(), r.getWidth(), r.getHeight()));
        }
        return boxes;
    }

    private Box screenBox() {
        return new Box(0, 0, getWidth(), getHeight());
    }

    private List<MapStyle.LegendItem> legendItems() {
        return MapStyle.legend(!snapshot.inactiveZones().isEmpty());
    }

    private Rectangle2D legendBox() {
        Rectangle2D size = overlays.isCollapsed(Overlay.LEGEND)
                ? MapPainter.chipSize(getFontMetrics(MapPainter.BOX_BOLD_FONT), Overlay.LEGEND.label())
                : MapPainter.legendSize(getFontMetrics(MapPainter.BOX_FONT), legendItems());
        return new Rectangle2D.Double(MapPainter.MARGIN, getHeight() - MapPainter.MARGIN - size.getHeight() - 14,
                size.getWidth(), size.getHeight());
    }

    private Rectangle2D readoutBox() {
        Rectangle2D size = overlays.isCollapsed(Overlay.READOUT)
                ? MapPainter.chipSize(getFontMetrics(MapPainter.BOX_BOLD_FONT), Overlay.READOUT.label())
                : new Rectangle2D.Double(0, 0, 170 + MapPainter.ARROW_SPACE, MapPainter.READOUT_HEIGHT);
        double w = size.getWidth();
        double h = size.getHeight();
        double y = getHeight() - h - 18;
        Rectangle2D box = new Rectangle2D.Double((getWidth() - w) / 2, y, w, h);
        Rectangle2D legend = legendBox();
        if (box.intersects(legend)) {
            box = new Rectangle2D.Double(legend.getMaxX() + 8, y, w, h);
        }
        if (box.getMaxX() > scaleAreaLeft()) {
            box = new Rectangle2D.Double(MapPainter.MARGIN, legend.getY() - h - 6, w, h);
        }
        return box;
    }

    private double scaleAreaLeft() {
        VesselMark selected = getSelectedVessel();
        if (selected != null && overlays.isOpen(Overlay.VESSEL_CARD)) {
            Rectangle2D open = cardBox(selected, true);
            if (open.getMaxY() > getHeight() - 120.0) {
                return open.getX() - 4 - 170.0;
            }
        }
        return getWidth() - 170.0;
    }

    private Rectangle2D cardBox(VesselMark vessel) {
        return cardBox(vessel, vessel != null && cardShownOpen(vessel));
    }

    private boolean cardShownOpen(VesselMark vessel) {
        if (!overlays.isOpen(Overlay.VESSEL_CARD)) {
            return false;
        }
        Rectangle2D open = cardBox(vessel, true);
        return !open.intersects(legendBox()) && !open.intersects(readoutBox()) && open.getMaxY() <= getHeight();
    }

    private Rectangle2D cardBox(VesselMark vessel, boolean open) {
        Rectangle2D size = !open && vessel != null
                ? MapPainter.chipSize(getFontMetrics(MapPainter.BOX_BOLD_FONT), cardChipName(vessel))
                : new Rectangle2D.Double(0, 0, MapPainter.CARD_WIDTH, vessel == null ? 0 : MapPainter.cardHeight(vessel));
        Rectangle2D box = new Rectangle2D.Double(getWidth() - size.getWidth() - MapPainter.MARGIN, HEADER_HEIGHT + 4.0,
                size.getWidth(), size.getHeight());
        double below = HEADER_HEIGHT + 4.0;
        boolean overlaps = false;
        for (Rectangle2D r : topLeftStack()) {
            overlaps |= r.intersects(box);
            below = Math.max(below, r.getMaxY() + 6);
        }
        return overlaps ? new Rectangle2D.Double(box.getX(), below, box.getWidth(), box.getHeight()) : box;
    }

    private double scaleRight(VesselMark selected) {
        if (selected != null && cardShownOpen(selected)) {
            Rectangle2D card = cardBox(selected);
            if (card.getMaxY() > getHeight() - 120.0) {
                return card.getX() - 4;
            }
        }
        return getWidth();
    }

    private static String cardChipName(VesselMark vessel) {
        return Overlay.VESSEL_CARD.label() + " " + (vessel.code() == null ? vessel.name() : vessel.code());
    }

    private List<Rectangle2D> topLeftStack() {
        List<Rectangle2D> stack = new ArrayList<>();
        if (mode == MapMode.MEASURE && !overlays.isHidden()) {
            stack.add(measureBox());
        }
        return stack;
    }

    private Rectangle2D measureBox() {
        double y = HEADER_HEIGHT + 4.0;
        Rectangle2D size = overlays.isCollapsed(Overlay.MEASURE)
                ? MapPainter.chipSize(getFontMetrics(MapPainter.BOX_BOLD_FONT), Overlay.MEASURE.label())
                : new Rectangle2D.Double(0, 0, Math.min(MapPainter.MEASURE_WIDTH, getWidth() - 2.0 * MapPainter.MARGIN),
                        MapPainter.MEASURE_HEIGHT);
        return new Rectangle2D.Double(MapPainter.MARGIN, y, size.getWidth(), size.getHeight());
    }

    private Rectangle2D measureClearBox() {
        Rectangle2D box = measureBox();
        return new Rectangle2D.Double(box.getMaxX() - 50, box.getY() + 22, 50, 20);
    }

    record OverlayHit(Overlay overlay, Rectangle2D area, Rectangle2D header) {
    }

    List<OverlayHit> overlayHits() {
        List<OverlayHit> hits = new ArrayList<>();
        if (overlays.isHidden()) {
            return hits;
        }
        VesselMark selected = getSelectedVessel();
        if (selected != null) {
            Rectangle2D card = cardBox(selected);
            hits.add(new OverlayHit(Overlay.VESSEL_CARD, card, cardShownOpen(selected) ? header(card, 28) : card));
        }
        if (mode == MapMode.MEASURE) {
            Rectangle2D box = measureBox();
            hits.add(new OverlayHit(Overlay.MEASURE, box, overlays.isOpen(Overlay.MEASURE) ? header(box, 24) : box));
        }
        Rectangle2D legend = legendBox();
        hits.add(new OverlayHit(Overlay.LEGEND, legend, overlays.isOpen(Overlay.LEGEND) ? header(legend, 24) : legend));
        if (overlays.isCollapsed(Overlay.READOUT) || cursor != null) {
            hits.add(new OverlayHit(Overlay.READOUT, readoutBox(), readoutBox()));
        }
        return hits;
    }

    private static Rectangle2D header(Rectangle2D box, double height) {
        return new Rectangle2D.Double(box.getX(), box.getY(), box.getWidth(), Math.min(height, box.getHeight()));
    }

    private OverlayHit overlayAt(double x, double y) {
        OverlayHit found = null;
        for (OverlayHit hit : overlayHits()) {
            if (hit.area().contains(x, y)) {
                found = hit;
            }
        }
        return found;
    }

    boolean overlayClick(double x, double y) {
        OverlayHit hit = overlayAt(x, y);
        if (hit == null) {
            return false;
        }
        if (hit.header().contains(x, y)) {
            toggleOverlay(hit.overlay());
        } else if (hit.overlay() == Overlay.MEASURE && measureClearBox().contains(x, y)) {
            clearMeasure();
        }
        return true;
    }

    /** Opens a collapsed overlay or collapses an open one. */
    public void toggleOverlay(Overlay overlay) {
        overlays.toggle(overlay);
        overlaysChanged();
    }

    /** Clears the measured points; the measure tool stays on. */
    public void clearMeasure() {
        measure.clear();
        repaint();
    }

    /** Hides every overlay, chips included; the scale bar and north arrow stay. */
    public void hideAllOverlays() {
        overlays.hideAll();
        overlaysChanged();
    }

    /** Shows every overlay again, all open. */
    public void showAllOverlays() {
        overlays.showAll();
        overlaysChanged();
    }

    static final String ZONE_LABELS_ITEM = "Restricted area names";

    /** Shows or hides the names written inside the restricted areas (Layers menu). */
    public void setZoneLabelsShown(boolean shown) {
        overlays.setOpen(Overlay.ZONE_LABELS, shown);
        overlaysChanged();
    }

    /** Returns which overlays are open, collapsed or hidden; for the screens and tests. */
    public OverlayState overlays() {
        return overlays;
    }

    private void overlaysChanged() {
        updateTitle();
        layoutVersion = -1;
        backgroundStale = true;
        repaint();
    }

    private static Rectangle toRectangle(Rectangle2D r) {
        return new Rectangle((int) Math.floor(r.getX()) - 1, (int) Math.floor(r.getY()) - 1,
                (int) Math.ceil(r.getWidth()) + 3, (int) Math.ceil(r.getHeight()) + 3);
    }

    private static Rectangle toRectangle(Box b) {
        return toRectangle(new Rectangle2D.Double(b.x(), b.y(), b.width(), b.height()));
    }

    private MapViewport.Bounds dataBounds() {
        if (!snapshot.water().isEmpty()) {
            return MapViewport.Bounds.of(snapshot.water());
        }
        List<GeoPoint> all = new ArrayList<>();
        snapshot.ports().forEach(p -> all.add(p.location()));
        snapshot.vessels().forEach(v -> all.add(v.position()));
        return MapViewport.Bounds.of(all);
    }

    private JComponent header() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));
        titleLabel.setOpaque(true);
        titleLabel.setBackground(MapStyle.PANEL);
        titleLabel.setForeground(Theme.TEXT);
        titleLabel.setFont(Theme.font(Font.BOLD, 13));
        titleLabel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(MapStyle.PANEL_BORDER),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        titleLabel.setIcon(new ArrowIcon(true));
        titleLabel.setHorizontalTextPosition(JLabel.LEFT);
        titleLabel.setIconTextGap(8);
        titleLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        titleLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleOverlay(Overlay.TITLE);
            }
        });
        JPanel left = new JPanel();
        left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.X_AXIS));
        left.setOpaque(false);
        titleLabel.setMinimumSize(new Dimension(60, 10));
        left.add(titleLabel);
        left.add(javax.swing.Box.createHorizontalGlue());
        bar.add(left, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        toolbar = buttons;
        buttons.setOpaque(false);
        measureButton.setToolTipText("Measure straight-line distances (ignores restricted areas); click again to stop");
        measureButton.setFocusable(false);
        measureButton.setVisible(false);
        measureButton.addActionListener(e -> setMode(measureButton.isSelected() ? MapMode.MEASURE : MapMode.VIEW));
        buttons.add(measureButton);
        JButton layers = button("Layers", "Hide or show all overlays", null);
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem hide = new javax.swing.JMenuItem("Hide all overlays");
        hide.addActionListener(e -> hideAllOverlays());
        javax.swing.JMenuItem show = new javax.swing.JMenuItem("Show all overlays");
        show.addActionListener(e -> showAllOverlays());
        menu.add(hide);
        menu.add(show);
        menu.addSeparator();
        javax.swing.JCheckBoxMenuItem zoneNamesItem = new javax.swing.JCheckBoxMenuItem(ZONE_LABELS_ITEM);
        zoneNamesItem.addActionListener(e -> setZoneLabelsShown(zoneNamesItem.isSelected()));
        menu.add(zoneNamesItem);
        layers.addActionListener(e -> {
            zoneNamesItem.setSelected(overlays.isOpen(Overlay.ZONE_LABELS));
            menu.show(layers, 0, layers.getHeight());
        });
        buttons.add(layers);
        buttons.add(button("Fit to water", "Show the whole navigable water", e -> fitToWater()));
        buttons.add(button("+", "Zoom in", e -> zoomBy(WHEEL_ZOOM)));
        buttons.add(button("−", "Zoom out", e -> zoomBy(1 / WHEEL_ZOOM)));
        bar.add(buttons, BorderLayout.EAST);
        return bar;
    }

    private static JButton button(String text, String tip, java.awt.event.ActionListener action) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.setFocusable(false);
        if (action != null) {
            b.addActionListener(action);
        }
        return b;
    }

    private static final class ArrowIcon implements javax.swing.Icon {

        private final boolean open;

        ArrowIcon(boolean open) {
            this.open = open;
        }

        @Override
        public void paintIcon(java.awt.Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                MapPainter.smooth(g2);
                MapPainter.paintArrow(g2, x + 5, y + 5, open, Theme.TEXT_MUTED);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return 10;
        }

        @Override
        public int getIconHeight() {
            return 10;
        }
    }

    @Override
    public void doLayout() {
        super.doLayout();
        updateTitle();
    }

    private int titleRoom() {
        int buttons = toolbar == null ? 0 : toolbar.getPreferredSize().width;
        return getWidth() - 20 - buttons - 8;
    }

    private void updateTitle() {
        boolean open = overlays.isOpen(Overlay.TITLE);
        titleLabel.setVisible(!overlays.isHidden());
        String withCounts = title + "  ·  " + count(snapshot.vessels().size(), "vessel") + "  ·  "
                + count(snapshot.ports().size(), "port");
        String text = open ? withCounts : title;
        if (open && getWidth() > 1 && textWidth(withCounts) > titleRoom()) {
            text = title;
        }
        titleLabel.setMinimumSize(new Dimension(Math.min(textWidth(title), Math.max(60, titleRoom())), 10));
        titleLabel.setText(text);
        titleLabel.setIcon(new ArrowIcon(open));
        titleLabel.setToolTipText(open ? "Click to collapse the title" : "Click to show the vessel and port counts");
    }

    private int textWidth(String text) {
        return getFontMetrics(titleLabel.getFont()).stringWidth(text) + 10 + 8 + 22;
    }

    String titleText() {
        return titleLabel.getText();
    }

    JLabel titleLabel() {
        return titleLabel;
    }

    boolean titleTextVisible() {
        return titleLabel.isVisible();
    }

    private static String count(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    private void zoomBy(double factor) {
        viewport.setSize(getWidth(), getHeight());
        viewport.zoom(factor);
        repaint();
    }

    private void installMouse() {
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                pressOnOverlay = overlayAt(e.getX(), e.getY()) != null;
                if (pressOnOverlay) {
                    pressPoint = null;
                    return;
                }
                if (shapePress(e.getX(), e.getY(), SwingUtilities.isRightMouseButton(e))) {
                    pressPoint = null;
                    return;
                }
                pressPoint = e.getPoint();
                lastDrag = e.getPoint();
                dragging = false;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (shapeDrag != ShapeDrag.NONE) {
                    shapeDrag(e.getX(), e.getY());
                    return;
                }
                if (pressPoint == null) {
                    return;
                }
                if (!dragging && pressPoint.distance(e.getPoint()) >= DRAG_THRESHOLD_PX) {
                    dragging = true;
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
                if (dragging) {
                    viewport.setSize(getWidth(), getHeight());
                    viewport.pan(e.getX() - lastDrag.x, e.getY() - lastDrag.y);
                    lastDrag = e.getPoint();
                    moveCursor(e.getPoint());
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (shapeDrag != ShapeDrag.NONE) {
                    shapeRelease();
                    return;
                }
                if (pressOnOverlay) {
                    pressOnOverlay = false;
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        overlayClick(e.getX(), e.getY());
                    }
                    return;
                }
                if (pressPoint != null && !dragging && mode == MapMode.MEASURE && SwingUtilities.isRightMouseButton(e)) {
                    pressKey(KeyEvent.VK_BACK_SPACE);
                }
                if (pressPoint != null && !dragging && SwingUtilities.isLeftMouseButton(e)) {
                    clickAt(e.getX(), e.getY(), e.getClickCount());
                }
                if (dragging) {
                    setCursor(mode == MapMode.VIEW ? Cursor.getDefaultCursor()
                            : Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
                }
                pressPoint = null;
                dragging = false;
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                viewport.setSize(getWidth(), getHeight());
                viewport.zoomAt(Math.pow(WHEEL_ZOOM, -e.getPreciseWheelRotation()), e.getX(), e.getY());
                repaint();
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                moveCursor(e.getPoint());
                OverlayHit hit = overlayAt(e.getX(), e.getY());
                if (hit != null) {
                    setCursor(hit.header().contains(e.getX(), e.getY()) ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                            : Cursor.getDefaultCursor());
                } else if (mode == MapMode.VIEW) {
                    setCursor(vesselAt(e.getX(), e.getY()) != null || chipAt(e.getX(), e.getY()) != null
                            ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                } else if (mode == MapMode.DRAW_POLYGON && draftClosed) {
                    setCursor(Cursor.getPredefinedCursor(shapeCursor(e.getX(), e.getY())));
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (cursor != null) {
                    cursor = null;
                    repaint(toRectangle(readoutBox()));
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    private enum ShapeDrag { NONE, CORNER, ALL }

    static final double HANDLE_TOLERANCE_PX = 8;

    private ShapeDrag shapeDrag = ShapeDrag.NONE;
    private int shapeCorner = -1;
    private transient GeoPoint shapeLast;

    private List<double[]> draftOnScreen() {
        viewport.setSize(getWidth(), getHeight());
        List<double[]> screen = new ArrayList<>();
        for (GeoPoint p : draft) {
            screen.add(new double[] {viewport.screenX(p.lng()), viewport.screenY(p.lat())});
        }
        return screen;
    }

    boolean shapePress(double x, double y, boolean right) {
        if (mode != MapMode.DRAW_POLYGON || !draftClosed || draft.size() < 3) {
            return false;
        }
        List<double[]> screen = draftOnScreen();
        int corner = ZoneEditModel.cornerAt(screen, x, y, HANDLE_TOLERANCE_PX);
        if (right) {
            if (corner >= 0) {
                setDraft(new ZoneEditModel(draft).deleteCorner(corner).corners());
                return true;
            }
            return false;
        }
        if (corner >= 0) {
            shapeDrag = ShapeDrag.CORNER;
            shapeCorner = corner;
            return true;
        }
        int edge = ZoneEditModel.edgeMidpointAt(screen, x, y, HANDLE_TOLERANCE_PX);
        if (edge >= 0) {
            ZoneEditModel model = new ZoneEditModel(draft);
            setDraft(model.insertCorner(edge, model.edgeMidpoint(edge)).corners());
            shapeDrag = ShapeDrag.CORNER;
            shapeCorner = edge + 1;
            return true;
        }
        if (ZoneEditModel.inside(screen, x, y)) {
            shapeDrag = ShapeDrag.ALL;
            shapeLast = viewport.toGeo(x, y);
            return true;
        }
        return false;
    }

    void shapeDrag(double x, double y) {
        viewport.setSize(getWidth(), getHeight());
        GeoPoint at = viewport.toGeo(x, y);
        ZoneEditModel model = new ZoneEditModel(draft);
        if (shapeDrag == ShapeDrag.CORNER) {
            setDraft(model.moveCorner(shapeCorner, at).corners());
        } else if (shapeDrag == ShapeDrag.ALL) {
            setDraft(model.moveAll(at.lat() - shapeLast.lat(), at.lng() - shapeLast.lng()).corners());
            shapeLast = at;
        }
    }

    void shapeRelease() {
        shapeDrag = ShapeDrag.NONE;
        shapeCorner = -1;
        shapeLast = null;
    }

    private void setDraft(List<GeoPoint> corners) {
        draft.clear();
        draft.addAll(corners);
        List<GeoPoint> copy = List.copyOf(draft);
        listeners.forEach(l -> l.polygonChanged(copy));
        repaint();
    }

    private int shapeCursor(double x, double y) {
        List<double[]> screen = draftOnScreen();
        if (draft.size() >= 3 && (ZoneEditModel.cornerAt(screen, x, y, HANDLE_TOLERANCE_PX) >= 0
                || ZoneEditModel.edgeMidpointAt(screen, x, y, HANDLE_TOLERANCE_PX) >= 0)) {
            return Cursor.HAND_CURSOR;
        }
        return draft.size() >= 3 && ZoneEditModel.inside(screen, x, y) ? Cursor.MOVE_CURSOR : Cursor.CROSSHAIR_CURSOR;
    }

    /** Returns whether the polygon being drawn can be saved (at least 3 corners, no crossing edges). */
    public boolean isDraftValid() {
        return new ZoneEditModel(draft).isValid();
    }

    /** Returns why the polygon being drawn cannot be saved, or null. */
    public String draftProblem() {
        return new ZoneEditModel(draft).problem();
    }

    private void moveCursor(Point p) {
        viewport.setSize(getWidth(), getHeight());
        cursor = viewport.toGeo(p.getX(), p.getY());
        repaint(toRectangle(readoutBox()));
    }

    private void installKeys() {
        bindKey(KeyEvent.VK_BACK_SPACE, "fleetops.map.backspace");
        bindKey(KeyEvent.VK_ESCAPE, "fleetops.map.escape");
    }

    private void bindKey(int keyCode, String name) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyCode, 0), name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                pressKey(keyCode);
            }
        });
    }

    void clickAt(double x, double y, int clickCount) {
        viewport.setSize(getWidth(), getHeight());
        if (mode != MapMode.VIEW) {
            closeListIfOpen();
        }
        switch (mode) {
            case VIEW -> {
                PortClusters.PortCluster chip = chipAt(x, y);
                if (chip != null && chip.layout().collapsed() && clickCount >= 2) {
                    zoomToPort(chip.port().portId());
                } else if (chip != null && chip.layout().collapsed() && chip.vessels().size() == 1) {
                    closeListIfOpen();
                    select(chip.vessels().get(0));
                } else if (chip != null) {
                    toggleList(chip);
                } else {
                    closeListIfOpen();
                    VesselMark vessel = vesselAt(x, y);
                    if (placeSelection) {
                        clickPlace(vessel == null ? x : Double.NaN, y);
                    }
                    select(vessel);
                }
            }
            case PICK_POINT -> {
                if (clickCount == 1) {
                    picked = viewport.toGeo(x, y);
                    GeoPoint point = picked;
                    listeners.forEach(l -> l.pointPicked(point));
                    repaint();
                }
            }
            case DRAW_POLYGON -> drawClick(x, y, clickCount);
            case MEASURE -> {
                if (clickCount == 1) {
                    measure.add(viewport.toGeo(x, y));
                    repaint();
                }
            }
            default -> throw new IllegalStateException("Unknown mode " + mode);
        }
    }

    private void clickPlace(double x, double y) {
        if (Double.isNaN(x)) {
            highlight(null, null);
            return;
        }
        PortMark port = MapHitTester.nearest(snapshot.ports(), PortMark::location, viewport, x, y, CLICK_TOLERANCE_PX);
        if (port != null) {
            highlight(port.portId(), null);
            listeners.forEach(l -> l.portSelected(port));
            return;
        }
        GeoPoint at = viewport.toGeo(x, y);
        ZoneShape zone = MapHitTester.topmostContaining(snapshot.zones(), ZoneShape::corners, at);
        ZoneShape found = zone != null ? zone
                : MapHitTester.topmostContaining(snapshot.inactiveZones(), ZoneShape::corners, at);
        highlight(null, found == null ? null : found.areaId());
        if (found != null) {
            listeners.forEach(l -> l.zoneSelected(found));
        }
    }

    private void drawClick(double x, double y, int clickCount) {
        if (clickCount >= 2) {
            if (!draftClosed && draft.size() >= 3) {
                draftClosed = true;
                List<GeoPoint> corners = List.copyOf(draft);
                listeners.forEach(l -> l.polygonClosed(corners));
                repaint();
            }
            return;
        }
        if (draftClosed) {
            return;
        }
        draft.add(viewport.toGeo(x, y));
        List<GeoPoint> corners = List.copyOf(draft);
        listeners.forEach(l -> l.polygonChanged(corners));
        repaint();
    }

    void pressKey(int keyCode) {
        if (keyCode == KeyEvent.VK_BACK_SPACE && mode == MapMode.MEASURE) {
            measure.removeLast();
            repaint();
        } else if (keyCode == KeyEvent.VK_BACK_SPACE && mode == MapMode.DRAW_POLYGON && !draft.isEmpty()) {
            draft.remove(draft.size() - 1);
            draftClosed = false;
            List<GeoPoint> corners = List.copyOf(draft);
            listeners.forEach(l -> l.polygonChanged(corners));
            repaint();
        } else if (keyCode == KeyEvent.VK_ESCAPE && openListPortId != null) {
            closeList();
        } else if (keyCode == KeyEvent.VK_ESCAPE) {
            switch (mode) {
                case DRAW_POLYGON -> clearDraft();
                case PICK_POINT -> clearPickedPoint();
                case VIEW -> select(null);
                case MEASURE -> clearMeasure();
                default -> throw new IllegalStateException("Unknown mode " + mode);
            }
        }
    }

    private void select(VesselMark vessel) {
        Integer id = vessel == null ? null : vessel.vesselId();
        if (Objects.equals(id, selectedVesselId)) {
            return;
        }
        selectedVesselId = id;
        selectionChanged();
        listeners.forEach(l -> l.vesselSelected(vessel));
        repaint();
    }

    private void selectFromList(int vesselId) {
        select(snapshot.vessel(vesselId));
    }

    private VesselMark vesselAt(double x, double y) {
        ensureLayout();
        ensurePlacement();
        VesselMark best = null;
        double bestDistance = CLICK_TOLERANCE_PX * CLICK_TOLERANCE_PX;
        for (VesselMark vessel : snapshot.vessels()) {
            double[] at = placement.positions().get(vessel.vesselId());
            if (at == null) {
                continue;
            }
            double d = (at[0] - x) * (at[0] - x) + (at[1] - y) * (at[1] - y);
            if (d <= bestDistance) {
                best = vessel;
                bestDistance = d;
            }
        }
        return best;
    }

    private PortClusters.PortCluster chipAt(double x, double y) {
        ensureLayout();
        ensurePlacement();
        for (PortClusters.PortCluster cluster : placement.clusters()) {
            Box chip = cluster.layout().overflowChip() != null ? cluster.layout().overflowChip() : cluster.layout().portChip();
            if (chip != null && x >= chip.x() && x <= chip.x() + chip.width() && y >= chip.y()
                    && y <= chip.y() + chip.height()) {
                return cluster;
            }
        }
        return null;
    }

    /** Opens the list of the vessels at a port, as clicking its chip does. */
    public boolean openPortList(int portId) {
        viewport.setSize(getWidth(), getHeight());
        ensureLayout();
        PortClusters.PortCluster cluster = placement.cluster(portId);
        if (cluster == null) {
            return false;
        }
        openListPortId = portId;
        refreshList();
        repaint();
        return true;
    }

    /** Closes the list of vessels at a port, if one is open. */
    public void closePortList() {
        closeList();
    }

    private void toggleList(PortClusters.PortCluster cluster) {
        if (Objects.equals(openListPortId, cluster.port().portId())) {
            closeList();
        } else {
            openListPortId = cluster.port().portId();
            refreshList();
            portList.focusRows();
        }
        repaint();
    }

    private void closeListIfOpen() {
        if (openListPortId != null) {
            closeList();
        }
    }

    private void closeList() {
        openListPortId = null;
        portList.setVisible(false);
        requestFocusInWindow();
        repaint();
    }

    private void refreshList() {
        if (openListPortId == null) {
            portList.setVisible(false);
            return;
        }
        PortClusters.PortCluster cluster = placement.cluster(openListPortId);
        if (cluster == null) {
            openListPortId = null;
            portList.setVisible(false);
            return;
        }
        portList.show(cluster.port(), cluster.vessels(), selectedVesselId, getHeight());
        int w = portList.getWidth();
        int h = portList.getHeight();
        double reach = PortClusterLayout.RADIUS_PX + PortClusterLayout.OVERFLOW_OFFSET_PX + 40;
        Box ring = Box.centred(cluster.x(), cluster.y(), 2 * reach, 2 * reach);
        double[][] wishes = {
            {cluster.x() + reach + 8, cluster.y() - h / 2.0},
            {cluster.x() - reach - 8 - w, cluster.y() - h / 2.0},
            {cluster.x() - w / 2.0, cluster.y() + reach + 8},
            {cluster.x() - w / 2.0, cluster.y() - reach - 8 - h}};
        double x = 0;
        double y = 0;
        double least = Double.MAX_VALUE;
        for (double[] wish : wishes) {
            double cx = clamp(wish[0], MapPainter.MARGIN, getWidth() - MapPainter.MARGIN - w);
            double cy = clamp(wish[1], HEADER_HEIGHT + 4.0, getHeight() - MapPainter.MARGIN - h);
            double covered = ChipLayout.overlap(new Box(cx, cy, w, h), List.of(ring));
            if (covered < least - 1e-9) {
                least = covered;
                x = cx;
                y = cy;
            }
        }
        listHost.setBounds(0, HEADER_HEIGHT, getWidth(), Math.max(0, getHeight() - HEADER_HEIGHT));
        portList.setLocation((int) x, (int) (y - HEADER_HEIGHT));
        portList.setVisible(true);
    }

    private static double clamp(double value, double min, double max) {
        return max < min ? min : Math.max(min, Math.min(max, value));
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        viewport.setSize(getWidth(), getHeight());
        OverlayHit hit = overlayAt(e.getX(), e.getY());
        if (hit != null) {
            String name = hit.overlay().label().toLowerCase(java.util.Locale.ROOT);
            if (!hit.header().contains(e.getX(), e.getY())) {
                return null;
            }
            return overlays.isOpen(hit.overlay()) ? "Click to collapse the " + name : "Click to show the " + name;
        }
        PortClusters.PortCluster chip = chipAt(e.getX(), e.getY());
        if (chip != null) {
            int count = chip.vessels().size();
            return chip.port().name() + ": " + count + " vessels. Click to " + (Objects.equals(openListPortId,
                    chip.port().portId()) ? "close" : "open") + " the list";
        }
        VesselMark vessel = vesselAt(e.getX(), e.getY());
        if (vessel != null) {
            return vessel.code() + " " + vessel.name() + " - " + vessel.state().label();
        }
        PortMark port = MapHitTester.nearest(snapshot.ports(), PortMark::location, viewport, e.getX(), e.getY(), 8);
        if (port != null) {
            return port.name() + (port.code() == null ? "" : " (" + port.code() + ")");
        }
        ZoneShape zone = MapHitTester.topmostContaining(snapshot.zones(), ZoneShape::corners,
                viewport.toGeo(e.getX(), e.getY()));
        if (zone != null) {
            return MapFormat.zoneTooltip(zone, true);
        }
        ZoneShape inactive = MapHitTester.topmostContaining(snapshot.inactiveZones(), ZoneShape::corners,
                viewport.toGeo(e.getX(), e.getY()));
        if (inactive != null) {
            return MapFormat.zoneTooltip(inactive, false);
        }
        return null;
    }
}
