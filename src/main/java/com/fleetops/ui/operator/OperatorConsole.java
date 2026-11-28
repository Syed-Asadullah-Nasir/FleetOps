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
import com.fleetops.ui.map.MapHost;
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
import javax.swing.JTabbedPane;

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
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger(OperatorConsole.class.getName());

    /** The three things the screen can show. */
    static final String LOADING = "loading";
    static final String MESSAGE = "message";
    static final String DASHBOARD = "dashboard";

    private static final String MAP_TITLE = "My vessel";
    private static final String PICK_TITLE = "Click the position of your vessel";

    /** The titles of the two pages, before a badge is added. */
    static final String PAGE_VESSEL = "My vessel";
    static final String PAGE_ACTIONS = "Report & update";

    private final transient OperatorServices services;
    private final transient User user;
    /** The cards. */
    private final CardLayout cards = new CardLayout();
    /** The stack. */
    private final JPanel stack = new JPanel(cards);
    /** The map. */
    private final LiveMapPanel map;
    /** The status. */
    private final StatusPanel status = new StatusPanel();
    /** The progress. */
    private final ProgressPanel progress;
    /** The incident form. */
    private final IncidentForm incidentForm;
    /** The assistance form. */
    private final AssistanceForm assistanceForm;
    /** The actions. */
    private final ActionsPanel actions;
    /** The reports. */
    private final MyReportsPanel reports;
    /** The chat panel. */
    private final OperatorChatPanel chatPanel;
    /** The "Show my voyage" button. */
    private final JButton voyageButton = UiKit.secondary("Show my voyage");
    /** The "Show my voyage" button. */
    private final JButton pickVoyageButton = UiKit.secondary("Show my voyage");
    /** The "Report incident" button. */
    private final JButton quickIncident = UiKit.secondary("Report incident");
    /** The "Request assistance" button. */
    private final JButton quickRequest = UiKit.danger("Request assistance");
    /** The pages. */
    private final JTabbedPane pages = new JTabbedPane();
    /** The overview map slot. */
    private final JPanel overviewMapSlot = new JPanel(new BorderLayout());
    /** The actions map slot. */
    private final JPanel actionsMapSlot = new JPanel(new BorderLayout());
    private final transient MapHost host;
    private final transient MapListener mapListener;
    private final transient UnreadTracker unread = new UnreadTracker();
    /** The forms split pane. */
    private JSplitPane formsSplit;
    /** Whether actions map placed. */
    private boolean actionsMapPlaced;
    /** The splits. */
    private final List<JSplitPane> splits = new ArrayList<>();
    /** The message card. */
    private final JPanel messageCard = UiKit.card();
    /** The message label. */
    private final WrappedLabel messageText = new WrappedLabel(" ", 560);
    /** Shows the message heading. */
    private final JLabel messageHeading = UiKit.heading(" ");
    private transient volatile Vessel vessel;
    private transient volatile Voyage voyage;
    private transient Integer chatVesselId;
    /** Whether map placed. */
    private boolean mapPlaced;
    /** The shown card. */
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
        // one map for both pages: it moves into the page that is open, so selection, zoom and the picked position
        // never differ between them, and only one map loads data (MapHost, as on the other role screens)
        mapListener = new MapListener() {
            @Override
            public void snapshotLoaded(MapSnapshot snapshot) {
                onSnapshot(snapshot);
            }

            @Override
            public void pointPicked(GeoPoint point) {
                onPointPicked(point);
            }
        };
        host = new MapHost(map);
        progress = new ProgressPanel(services.voyages(), this::pickMode, this::afterProgress);
        incidentForm = new IncidentForm(services.incidents(), this::afterReport, this::showRequestTab);
        assistanceForm = new AssistanceForm(services.incidents(), services.chat(), List.of(), saved -> afterReport(),
                () -> { });
        actions = new ActionsPanel(progress, incidentForm, assistanceForm, this::loadLinkableIncidents);
        chatPanel = new OperatorChatPanel(services.chat(), services.events());
        reports = new MyReportsPanel(services.incidents(), services.events(), chatPanel::showRecord);
        for (JButton button : new JButton[] {voyageButton, pickVoyageButton}) {
            button.setToolTipText("Zoom the map to your vessel and the rest of its route");
            button.addActionListener(e -> fitToVoyage());
        }
        quickIncident.setToolTipText("Open Report & update with the incident form");
        quickIncident.addActionListener(e -> showActions(ActionsPanel.INCIDENT));
        quickRequest.setToolTipText("Open Report & update with the help request form");
        quickRequest.addActionListener(e -> showActions(ActionsPanel.REQUEST));
        reports.setOnLoaded(rows -> {
            unread.reportsLoaded(rows);
            if (onVesselPage()) {
                unread.reportsSeen();
            }
            updateBadges();
        });
        chatPanel.setOnLoaded(history -> {
            unread.messagesLoaded(history);
            if (!onVesselPage()) {
                unread.messagesSeen();
            }
            updateBadges();
        });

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
     * The two pages: "My vessel" to watch, "Report &amp; update" to act. Each keeps its own dividers while the screen
     * is open; the map moves into the page that is open.
     */
    private JComponent dashboard() {
        reports.setMinimumSize(new Dimension(240, 90));
        chatPanel.setMinimumSize(new Dimension(240, 110));
        pages.setFont(Theme.font(java.awt.Font.BOLD, 15));
        pages.addTab(PAGE_VESSEL, vesselPage());
        pages.addTab(PAGE_ACTIONS, actionsPage());
        pages.setMnemonicAt(0, java.awt.event.KeyEvent.VK_M);
        pages.setMnemonicAt(1, java.awt.event.KeyEvent.VK_P);
        pages.setToolTipTextAt(0, "Your vessel and voyage, the map and your reports (Alt+M)");
        pages.setToolTipTextAt(1, "Update progress, report an incident, ask for help, chat with the Dispatcher (Alt+P)");
        pages.addChangeListener(e -> pageShown());
        host.showIn(overviewMapSlot, mapListener);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
        holder.add(pages, BorderLayout.CENTER);
        return holder;
    }

    /**
     * "My vessel": the vessel and voyage card on the left; the map above "My reports" on the right; two buttons that
     * jump to the forms.
     */
    private JComponent vesselPage() {
        JPanel quick = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 4));
        quick.setOpaque(false);
        JLabel ask = new JLabel("Something to report?");
        ask.setForeground(Theme.TEXT_MUTED);
        quick.add(ask);
        quick.add(quickIncident);
        quick.add(quickRequest);
        JSplitPane right = split(JSplitPane.VERTICAL_SPLIT,
                mapColumn("Map · your vessel only", voyageButton, overviewMapSlot), reports, 0.55, 0.56);
        JSplitPane main = split(JSplitPane.HORIZONTAL_SPLIT, status, right, 0.35, 0.36);
        JPanel page = new JPanel(new BorderLayout(0, 2));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        page.add(quick, BorderLayout.NORTH);
        page.add(main, BorderLayout.CENTER);
        return page;
    }

    /**
     * "Report &amp; update": the forms card, as tall as the open form, above the chat on the left; the map for "Pick
     * on map" on the right.
     */
    private JComponent actionsPage() {
        formsSplit = split(JSplitPane.VERTICAL_SPLIT, actions, chatPanel, 0.0, -1);
        actions.tabs().addChangeListener(e -> javax.swing.SwingUtilities.invokeLater(() -> SplitLayout.reapply(formsSplit)));
        JSplitPane main = split(JSplitPane.HORIZONTAL_SPLIT, formsSplit,
                mapColumn("Map · Pick on map sets the position", pickVoyageButton, actionsMapSlot), 0.55, 0.56);
        JPanel page = new JPanel(new BorderLayout());
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        page.add(main, BorderLayout.CENTER);
        return page;
    }

    /** A map area with its title bar and "Show my voyage"; the shared map is put into {@code slot} when shown. */
    private static JPanel mapColumn(String title, JButton voyage, JPanel slot) {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 8));
        bar.add(UiKit.subheading(title), BorderLayout.WEST);
        bar.add(voyage, BorderLayout.EAST);
        slot.setOpaque(false);
        JPanel column = new JPanel(new BorderLayout());
        column.setBackground(Theme.SURFACE);
        column.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        column.add(bar, BorderLayout.NORTH);
        column.add(slot, BorderLayout.CENTER);
        column.setMinimumSize(new Dimension(240, 160));
        return column;
    }

    /** A page was opened: the map moves there, picking ends, and what is on that page counts as seen. */
    private void pageShown() {
        boolean vesselPage = onVesselPage();
        progress.cancelPicking();
        host.showIn(vesselPage ? overviewMapSlot : actionsMapSlot, mapListener);
        map.setTitle(MAP_TITLE);
        if (vesselPage) {
            unread.reportsSeen();
        } else {
            unread.messagesSeen();
            if (!actionsMapPlaced) {
                // the first time, once the map has its size on this page, zoom to the voyage as on "My vessel"
                actionsMapPlaced = true;
                javax.swing.SwingUtilities.invokeLater(this::fitToVoyage);
            }
        }
        updateBadges();
    }

    private boolean onVesselPage() {
        return pages.getSelectedIndex() <= 0;
    }

    /** Puts the counts of what is new into the page titles: answers on "My vessel", messages on the other. */
    private void updateBadges() {
        if (pages.getTabCount() < 2) {
            return;
        }
        pages.setTitleAt(0, UnreadTracker.title(PAGE_VESSEL, unread.unreadReports()));
        pages.setTitleAt(1, UnreadTracker.title(PAGE_ACTIONS, unread.unreadMessages()));
    }

    /**
     * Opens "Report &amp; update" with one form selected, for the quick buttons of "My vessel".
     *
     * @param form the form's tab title, for example {@link ActionsPanel#INCIDENT}
     */
    void showActions(String form) {
        pages.setSelectedIndex(1);
        actions.showTab(form);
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

    /** What one load found: the state of the account, the active voyage and the fuel numbers. */
    private record Loaded(OperatorState state, Voyage voyage, FuelFacts fuel) {
    }

    /** Loads the operator's vessel, active voyage and fuel numbers in the background (FR-33, FR-51, FR-85). */
    public void reload() {
        Background.run(() -> {
            OperatorState state = OperatorState.of(services.vessels().vesselOfOperator(user.getUserId()));
            Voyage active = state.isReady() ? services.voyages().myActiveVoyage().orElse(null) : null;
            return new Loaded(state, active, state.isReady() ? fuelFacts(state.vessel()) : null);
        }, this::apply, error -> ErrorDialogs.show(this, error));
    }

    /**
     * The reserve and the range from {@code FuelService}, the Dispatcher's numbers. A setting that cannot be read
     * leaves the two lines "not available" instead of blocking the whole screen; the problem is logged.
     */
    private FuelFacts fuelFacts(Vessel of) {
        try {
            return new FuelFacts(services.fuel().minimumReserveT(), services.fuel().rangeNm(of));
        } catch (RuntimeException e) {
            LOGGER.log(java.util.logging.Level.WARNING, "The fuel reserve or range could not be worked out", e);
            return null;
        }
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
        status.showFuel(loaded.fuel());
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

    /** @return the two pages */
    JTabbedPane pages() {
        return pages;
    }

    /** @return where the map sits on "My vessel" */
    JPanel overviewMapSlot() {
        return overviewMapSlot;
    }

    /** @return where the map sits on "Report &amp; update" */
    JPanel actionsMapSlot() {
        return actionsMapSlot;
    }

    /** @return the quick button "Report incident" of "My vessel" */
    JButton quickIncident() {
        return quickIncident;
    }

    /** @return the quick button "Request assistance" of "My vessel" */
    JButton quickRequest() {
        return quickRequest;
    }

    /** @return the divider between the forms card and the chat */
    JSplitPane formsSplit() {
        return formsSplit;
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
