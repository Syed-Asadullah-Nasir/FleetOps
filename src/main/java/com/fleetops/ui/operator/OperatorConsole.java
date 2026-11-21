package com.fleetops.ui.operator;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import com.fleetops.ui.map.OverlayState;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;

/**
 * The Vessel Operator screen (FR-02, NFR-05). Four adjustable areas, each behind a divider the operator can drag
 * or collapse with one click: on the left the vessel and voyage details above a large map that shows only the
 * operator's vessel (FR-60) and opens on its voyage; on the right the actions card (Update progress, Report
 * incident, Request assistance; FR-58, FR-45, FR-46) above "My reports" with the selected report's details
 * (FR-51) and the chat with the Dispatchers (FR-48). Every main task is at most two clicks away: the tab, the
 * button.
 *
 * <p>An account without a vessel, or with a retired one, can log in but only sees an explanation and is offered no
 * action (FR-85). The screen follows the database: it reloads when a service in this window or the change poller,
 * for another window, announces a change (FR-43, NFR-02), so a Dispatcher's answer or a vessel that the simulated
 * clock moved shows up without a click. The panels only call the services in {@link OperatorServices}, in the
 * background (NFR-03); every rule and permission is the services' (NFR-11).
 */
public class OperatorConsole extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The three things the screen can show. */
    static final String LOADING = "loading";
    static final String MESSAGE = "message";
    static final String DASHBOARD = "dashboard";

    private static final String MAP_TITLE = "My vessel";
    private static final String PICK_TITLE = "Click the position of your vessel";

    private final transient OperatorServices services;
    private final transient User user;
    private final CardLayout cards = new CardLayout();
    private final JPanel stack = new JPanel(cards);
    private final LiveMapPanel map;
    private final StatusPanel status = new StatusPanel();
    private final ProgressPanel progress;
    private final IncidentForm incidentForm;
    private final AssistanceForm assistanceForm;
    private final ActionsPanel actions;
    private final MyReportsPanel reports;
    private final OperatorChatPanel chatPanel;
    private final JButton voyageButton = UiKit.secondary("Show my voyage");
    private final List<JSplitPane> splits = new ArrayList<>();
    private final JPanel messageCard = UiKit.card();
    private final WrappedLabel messageText = new WrappedLabel(" ", 560);
    private final JLabel messageHeading = UiKit.heading(" ");
    private transient volatile Vessel vessel;
    private transient volatile Voyage voyage;
    private transient Integer chatVesselId;
    private boolean mapPlaced;
    private String shownCard = LOADING;

    /**
     * Builds the screen and loads the operator's vessel in the background. Called on the Swing thread.
     *
     * @param services the services the screen uses
     * @param user the logged-in Vessel Operator
     */
    public OperatorConsole(OperatorServices services, User user) {
        super(new BorderLayout());
        this.services = Objects.requireNonNull(services, "services");
        this.user = Objects.requireNonNull(user, "user");
        setBackground(Theme.BACKGROUND);

        map = new LiveMapPanel(services.map()::snapshot, services.events());
        map.setMeasureEnabled(false);
        map.setTitle(MAP_TITLE);
        // the details card already says everything the vessel card would, so the card starts as its small chip
        map.overlays().setOpen(OverlayState.Overlay.VESSEL_CARD, false);
        map.addMapListener(new MapListener() {
            @Override
            public void snapshotLoaded(MapSnapshot snapshot) {
                onSnapshot(snapshot);
            }

            @Override
            public void pointPicked(GeoPoint point) {
                onPointPicked(point);
            }
        });
        progress = new ProgressPanel(services.voyages(), this::pickMode, this::afterProgress);
        incidentForm = new IncidentForm(services.incidents(), this::afterReport, this::showRequestTab);
        assistanceForm = new AssistanceForm(services.incidents(), services.chat(), List.of(), saved -> afterReport(),
                () -> { });
        actions = new ActionsPanel(progress, incidentForm, assistanceForm, this::loadLinkableIncidents);
        chatPanel = new OperatorChatPanel(services.chat(), services.events());
        reports = new MyReportsPanel(services.incidents(), services.events(), chatPanel::showRecord);
        voyageButton.setToolTipText("Zoom the map to your vessel and the rest of its route");
        voyageButton.addActionListener(e -> fitToVoyage());

        stack.setOpaque(false);
        stack.add(loadingCard(), LOADING);
        stack.add(messageCard(), MESSAGE);
        stack.add(dashboard(), DASHBOARD);
        add(stack, BorderLayout.CENTER);
        cards.show(stack, LOADING);

        EventReload.attach(this, services.events(), this::reload, FleetEventType.VESSEL_MOVED,
                FleetEventType.VOYAGE_CHANGED, FleetEventType.ALERT_RAISED, FleetEventType.INCIDENT_REPORTED,
                FleetEventType.ZONE_CHANGED, FleetEventType.PORT_CHANGED);
        reload();
    }

    private JPanel loadingCard() {
        JPanel card = new JPanel(new BorderLayout());
        card.setOpaque(false);
        JLabel loading = new JLabel("Loading your vessel…", JLabel.CENTER);
        loading.setForeground(Theme.TEXT_MUTED);
        card.add(loading, BorderLayout.CENTER);
        return card;
    }

    /** The explanation shown instead of the screen when the account has no usable vessel (FR-85). */
    private JPanel messageCard() {
        messageText.setForeground(Theme.TEXT);
        messageCard.setLayout(new BorderLayout(0, 8));
        messageCard.add(messageHeading, BorderLayout.NORTH);
        messageCard.add(messageText, BorderLayout.CENTER);
        JPanel centred = new JPanel(new GridBagLayout());
        centred.setOpaque(false);
        centred.add(messageCard);
        return centred;
    }

    /**
     * The four areas. Each divider can be dragged, and its small arrows collapse one side completely; the first
     * layout gives the map most of the left column and the reports and the chat half of the right one each.
     */
    private JComponent dashboard() {
        JPanel mapBar = new JPanel(new BorderLayout(8, 0));
        mapBar.setOpaque(false);
        mapBar.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 8));
        mapBar.add(UiKit.subheading("Map · your vessel only"), BorderLayout.WEST);
        mapBar.add(voyageButton, BorderLayout.EAST);
        JPanel mapColumn = new JPanel(new BorderLayout());
        mapColumn.setBackground(Theme.SURFACE);
        mapColumn.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        mapColumn.add(mapBar, BorderLayout.NORTH);
        mapColumn.add(map, BorderLayout.CENTER);
        mapColumn.setMinimumSize(new Dimension(240, 160));
        reports.setMinimumSize(new Dimension(240, 90));
        chatPanel.setMinimumSize(new Dimension(240, 110));

        JSplitPane left = split(JSplitPane.VERTICAL_SPLIT, status, mapColumn, 0.3, 0.38);
        JSplitPane lower = split(JSplitPane.VERTICAL_SPLIT, reports, chatPanel, 0.55, 0.58);
        JSplitPane right = split(JSplitPane.VERTICAL_SPLIT, actions, lower, 0.0, -1);
        JSplitPane main = split(JSplitPane.HORIZONTAL_SPLIT, left, right, 0.45, 0.44);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        holder.add(main, BorderLayout.CENTER);
        return holder;
    }

    /**
     * Makes one adjustable divider.
     *
     * @param orientation horizontal or vertical
     * @param first the left or top side
     * @param second the right or bottom side
     * @param weight how much of a change in size goes to the first side
     * @param start where the divider starts, as a share, or -1 for the first side's preferred size (the actions
     *        card keeps the height its form needs)
     */
    private JSplitPane split(int orientation, Component first, Component second, double weight, double start) {
        JSplitPane pane = new JSplitPane(orientation, true, first, second);
        pane.setOneTouchExpandable(true);
        pane.setResizeWeight(weight);
        pane.setDividerSize(9);
        pane.setBorder(null);
        pane.setOpaque(false);
        // the divider follows the window until the operator moves it; then the operator's position stands
        if (start >= 0) {
            SplitLayout.keepShare(pane, start);
        } else {
            SplitLayout.keepPreferredFirst(pane);
        }
        splits.add(pane);
        return pane;
    }

    // --- loading and showing ------------------------------------------------------------------------

    /** What one load found: the state of the account and the active voyage. */
    private record Loaded(OperatorState state, Voyage voyage) {
    }

    /** Loads the operator's vessel and active voyage in the background (FR-51, FR-85). */
    public void reload() {
        Background.run(() -> {
            OperatorState state = OperatorState.of(services.vessels().vesselOfOperator(user.getUserId()));
            Voyage active = state.isReady() ? services.voyages().myActiveVoyage().orElse(null) : null;
            return new Loaded(state, active);
        }, this::apply, error -> ErrorDialogs.show(this, error));
    }

    private void apply(Loaded loaded) {
        OperatorState state = loaded.state();
        voyage = loaded.voyage();
        vessel = state.vessel();
        if (!state.isReady()) {
            showMessage(state);
            return;
        }
        boolean wasReady = DASHBOARD.equals(shownCard);
        show(DASHBOARD);
        progress.showVessel(vessel, false);
        incidentForm.setActionsEnabled(true);
        assistanceForm.setActionsEnabled(true);
        if (!wasReady) {
            // the reports are only loaded for a usable vessel; later changes reach them through the events
            reports.reload();
        }
        int id = vessel.getVesselId();
        if (chatVesselId == null || chatVesselId != id) {
            chatVesselId = id;
            chatPanel.showVessel(id);
        }
        renderStatus(map.getSnapshot());
    }

    private void showMessage(OperatorState state) {
        messageHeading.setText(state.kind() == OperatorState.Kind.RETIRED ? "Your vessel is retired" : "No vessel assigned");
        messageText.setPlainText(state.message());
        show(MESSAGE);
        status.show(null);
        progress.showVessel(null, false);
        incidentForm.setActionsEnabled(false);
        assistanceForm.setActionsEnabled(false);
        chatVesselId = null;
        chatPanel.showVessel(null);
    }

    private void show(String card) {
        shownCard = card;
        cards.show(stack, card);
    }

    private void renderStatus(MapSnapshot snapshot) {
        Vessel shown = vessel;
        if (shown == null) {
            return;
        }
        int id = shown.getVesselId();
        MapSnapshot.VesselMark mark = snapshot == null ? null : snapshot.vessel(id);
        MapSnapshot.RouteLine route = snapshot == null ? null : snapshot.routeOf(id);
        status.show(OperatorStatus.of(shown, voyage, mark), OperatorDetails.of(shown, voyage, mark, route),
                mark == null ? null : mark.state());
    }

    /**
     * The map has a new snapshot: the marker colour, port, alerts and route of the vessel may have changed. The
     * first time the vessel is on the map, the map selects it and zooms to its voyage.
     */
    void onSnapshot(MapSnapshot snapshot) {
        renderStatus(snapshot);
        Vessel shown = vessel;
        if (!mapPlaced && shown != null && snapshot.vessel(shown.getVesselId()) != null) {
            map.selectVessel(shown.getVesselId(), false);
            mapPlaced = fitToVoyage();
        }
    }

    /**
     * Zooms the map to the vessel and its route ("Show my voyage"); without a route, to the vessel and the area
     * around it.
     *
     * @return {@code true} if the map moved
     */
    boolean fitToVoyage() {
        Vessel shown = vessel;
        MapSnapshot snapshot = map.getSnapshot();
        MapSnapshot.VesselMark mark = shown == null ? null : snapshot.vessel(shown.getVesselId());
        if (mark == null) {
            return false;
        }
        List<GeoPoint> points = new ArrayList<>();
        points.add(mark.position());
        MapSnapshot.RouteLine route = snapshot.routeOf(shown.getVesselId());
        if (route != null) {
            points.addAll(route.points());
        } else {
            // about 60 NM around the vessel, so the coast and the nearest ports are in view
            points.add(new GeoPoint(mark.position().lat() + 1, mark.position().lng() + 1));
            points.add(new GeoPoint(mark.position().lat() - 1, mark.position().lng() - 1));
        }
        return map.fitTo(points);
    }

    // --- the forms ----------------------------------------------------------------------------------

    private void pickMode(boolean on) {
        map.setMode(on ? MapMode.PICK_POINT : MapMode.VIEW);
        map.setTitle(on ? PICK_TITLE : MAP_TITLE);
        if (on) {
            map.requestFocusInWindow();
        }
    }

    /** The operator clicked a position on the map for the progress form (FR-58). */
    void onPointPicked(GeoPoint point) {
        pickMode(false);
        progress.setPosition(point);
    }

    private void afterProgress() {
        reload();
        map.refresh();
    }

    private void afterReport() {
        reports.reload();
        chatPanel.reload();
    }

    /** Opens the Request assistance tab (FR-46), for example from the button of the incident form. */
    void showRequestTab() {
        actions.showTab(ActionsPanel.REQUEST);
    }

    /** Loads the operator's own incidents, which a help request can be linked to, in the background (FR-46). */
    private void loadLinkableIncidents() {
        if (vessel != null) {
            UiKit.run(this, services.incidents()::myIncidents, assistanceForm::setOwnIncidents);
        }
    }

    // --- for tests ----------------------------------------------------------------------------------

    /** @return the card that is shown: loading, message or dashboard */
    String shownCard() {
        return shownCard;
    }

    /** @return the explanation of an account without a usable vessel */
    String messageText() {
        return messageText.getText();
    }

    /** @return the heading of the explanation */
    String messageHeading() {
        return messageHeading.getText();
    }

    /** @return the details card */
    StatusPanel status() {
        return status;
    }

    /** @return the progress form */
    ProgressPanel progress() {
        return progress;
    }

    /** @return the incident form */
    IncidentForm incidentForm() {
        return incidentForm;
    }

    /** @return the help request form */
    AssistanceForm assistanceForm() {
        return assistanceForm;
    }

    /** @return the actions card */
    ActionsPanel actions() {
        return actions;
    }

    /** @return the list of own reports */
    MyReportsPanel reports() {
        return reports;
    }

    /** @return the chat */
    OperatorChatPanel chat() {
        return chatPanel;
    }

    /** @return the map */
    LiveMapPanel map() {
        return map;
    }

    /** @return the "Show my voyage" button */
    JButton voyageButton() {
        return voyageButton;
    }

    /** @return the four dividers: details and map, reports and chat, actions and the rest, left and right */
    List<JSplitPane> splits() {
        return List.copyOf(splits);
    }

    /** @return the vessel as last loaded */
    Vessel vessel() {
        return vessel;
    }

    /**
     * Shows a report's messages in the chat, as selecting it in the list does.
     *
     * @param row the report
     */
    void selectReport(CaseRow row) {
        chatPanel.showRecord(row);
    }
}
