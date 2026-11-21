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
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;

/**
 * The Vessel Operator screen (FR-02, NFR-05), laid out as in the mockup: the assigned vessel and a map that shows
 * only that vessel (FR-60) on the left; the progress form (FR-58) and the incident form with the "Request
 * assistance" button (FR-45, FR-46) on top right; "My reports" with the Dispatchers' responses (FR-51) and the chat
 * with the Dispatchers (FR-48) below them. Each main task is at most three clicks away: the field, the form, the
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
    private final MyReportsPanel reports;
    private final OperatorChatPanel chatPanel;
    private final JPanel messageCard = UiKit.card();
    private final WrappedLabel messageText = new WrappedLabel(" ", 560);
    private final JLabel messageHeading = UiKit.heading(" ");
    private transient volatile Vessel vessel;
    private transient volatile Voyage voyage;
    private transient Integer chatVesselId;
    private boolean vesselSelected;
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
        // the status card already says everything the vessel card would, so the card starts as its small chip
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
        incidentForm = new IncidentForm(services.incidents(), this::afterReport, this::openAssistance);
        chatPanel = new OperatorChatPanel(services.chat(), services.events());
        reports = new MyReportsPanel(services.incidents(), services.events(), chatPanel::showRecord);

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

    private JPanel dashboard() {
        JPanel mapSlot = new JPanel(new BorderLayout());
        mapSlot.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        mapSlot.add(map, BorderLayout.CENTER);

        JSplitPane lower = new JSplitPane(JSplitPane.VERTICAL_SPLIT, reports, chatPanel);
        lower.setResizeWeight(0.5);
        lower.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean placed;

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!placed && lower.getHeight() > 0) {
                    // the reports and the chat start with half of the space each, instead of the table's preferred size
                    placed = true;
                    lower.setDividerLocation(0.5);
                }
            }
        });
        lower.setBorder(null);
        lower.setOpaque(false);
        lower.setContinuousLayout(true);

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        grid.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        place(grid, status, 0, 0, 1, 0.34, 0.0);
        place(grid, mapSlot, 0, 1, 1, 0.34, 1.0);
        place(grid, progress, 1, 0, 1, 0.33, 0.0);
        place(grid, incidentForm, 2, 0, 1, 0.33, 0.0);
        place(grid, lower, 1, 1, 2, 0.66, 1.0);
        return grid;
    }

    private static void place(JPanel grid, Component component, int x, int y, int width, double weightX,
            double weightY) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.gridwidth = width;
        c.weightx = weightX;
        c.weighty = weightY;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(6, 6, 6, 6);
        grid.add(component, c);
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
        chatVesselId = null;
        chatPanel.showVessel(null);
    }

    private void show(String card) {
        shownCard = card;
        cards.show(stack, card);
    }

    private void renderStatus(MapSnapshot snapshot) {
        Vessel shown = vessel;
        if (shown != null) {
            status.show(OperatorStatus.of(shown, voyage, snapshot == null ? null : snapshot.vessel(shown.getVesselId())));
        }
    }

    /** The map has a new snapshot: the marker colour and port of the vessel may have changed. */
    void onSnapshot(MapSnapshot snapshot) {
        renderStatus(snapshot);
        Vessel shown = vessel;
        if (!vesselSelected && shown != null && snapshot.vessel(shown.getVesselId()) != null) {
            vesselSelected = map.selectVessel(shown.getVesselId(), true);
        }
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

    /** Opens the help request form with the operator's own incidents to choose from (FR-46). */
    void openAssistance() {
        UiKit.run(this, services.incidents()::myIncidents, own -> AssistanceDialog.show(this, services.incidents(),
                services.chat(), own, saved -> {
                    UiKit.info(this, OperatorText.requestSent(saved));
                    reports.reload();
                    chatPanel.reload();
                }));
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

    /** @return the status card */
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
