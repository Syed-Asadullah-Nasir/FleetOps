package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapStyle;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The selected voyage in the Voyages tab: its status (FR-31), route, distance, arrival time and fuel check
 * (FR-25, FR-37), and the buttons Start, Hold, Resume, Recalculate (FR-30), Edit and Cancel (FR-32). For a
 * voyage without a route it shows the {@link NoRoutePanel} with the options (FR-26 to FR-29).
 *
 * <p>Resume calculates the route again: a held voyage continues if a route exists, otherwise it stays held
 * and the cause is shown as a message, not as an error. {@link VoyageActions} only enables the buttons; the
 * service checks every action (NFR-11).
 */
public class VoyageDetailPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int WIDTH = 460;

    private final transient VoyageService voyages;
    private final transient Consumer<Voyage> onChanged;
    private final transient Consumer<Voyage> onEdit;
    /** Shows the title. */
    private final JLabel title = UiKit.subheading("No voyage selected");
    /** The status label. */
    private final JLabel statusValue = new JLabel();
    /** The route label. */
    private final JLabel routeValue = new JLabel();
    /** The location label. */
    private final JLabel locationValue = new JLabel();
    private final transient IntFunction<MapSnapshot.VesselMark> markOf;
    /** The departure label. */
    private final JLabel departureValue = new JLabel();
    /** The distance label. */
    private final JLabel distanceValue = new JLabel();
    /** The ETA label. */
    private final JLabel etaValue = new JLabel();
    /** The fuel label. */
    private final JLabel fuelValue = new JLabel();
    /** The message label. */
    private final WrappedLabel messageLabel = new WrappedLabel(" ", WIDTH - 10);
    /** The blue box that says why the vessel is docked (not the red no-route box). */
    private final WrappedLabel dockedLabel = new WrappedLabel(" ", WIDTH - 40);
    /** The docked box. */
    private final JPanel dockedBox = new JPanel(new BorderLayout());
    /** The docked text. */
    private String dockedText;
    /** The "Start" button. */
    private final JButton startButton = UiKit.primary("Start");
    /** The "Hold" button. */
    private final JButton holdButton = UiKit.secondary("Hold");
    /** The "Resume" button. */
    private final JButton resumeButton = UiKit.secondary("Resume");
    /** The "Recalculate" button. */
    private final JButton recalculateButton = UiKit.secondary("Recalculate");
    /** The "Edit" button. */
    private final JButton editButton = UiKit.secondary("Edit");
    /** The "Cancel voyage" button. */
    private final JButton cancelButton = UiKit.danger("Cancel voyage");
    /** The details. */
    private final JPanel details = new JPanel();
    private static final java.awt.Color DOCKED_BACKGROUND = new java.awt.Color(0xE8, 0xF0, 0xFB);
    /** The no route. */
    private final NoRoutePanel noRoute;
    private transient Voyage voyage;
    /** The message. */
    private String message = "";

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param onChanged receives the voyage after an action changed it (with its route message), or a voyage with
     *        only its id when the action returned nothing
     * @param onEdit receives the voyage the Dispatcher wants to edit in the form
     */
    public VoyageDetailPanel(VoyageService voyages, Consumer<Voyage> onChanged, Consumer<Voyage> onEdit) {
        this(voyages, onChanged, onEdit, vesselId -> null);
    }

    /**
     * Creates the panel with the vessel's location. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param onChanged receives the voyage after an action changed it
     * @param onEdit receives the voyage the Dispatcher wants to edit in the form
     * @param markOf the vessel on the map by vessel id, or {@code null} if the map does not show it; gives its
     *        location and whether it is already at its destination or waiting at a port
     */
    public VoyageDetailPanel(VoyageService voyages, Consumer<Voyage> onChanged, Consumer<Voyage> onEdit,
            IntFunction<MapSnapshot.VesselMark> markOf) {
        super(new BorderLayout(0, 8));
        this.markOf = Objects.requireNonNull(markOf, "markOf");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.onChanged = Objects.requireNonNull(onChanged, "onChanged");
        this.onEdit = Objects.requireNonNull(onEdit, "onEdit");
        setOpaque(false);
        noRoute = new NoRoutePanel(voyages, id -> onChanged.accept(idOnly(id)));

        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.setOpaque(false);
        UiKit.Form form = new UiKit.Form()
                .add("Status", statusValue)
                .add("Route", routeValue)
                .add("Vessel location", locationValue)
                .add("Departure", departureValue)
                .add("Distance", distanceValue)
                .add("Estimated arrival", etaValue)
                .add("Fuel check", fuelValue);
        form.setAlignmentX(LEFT_ALIGNMENT);
        messageLabel.setForeground(Theme.TEXT_MUTED);
        messageLabel.setAlignmentX(LEFT_ALIGNMENT);
        JPanel buttons = new JPanel(new GridLayout(2, 3, 6, 6));
        buttons.setOpaque(false);
        for (JButton button : new JButton[] {startButton, holdButton, resumeButton, recalculateButton, editButton,
            cancelButton}) {
            buttons.add(button);
        }
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        dockedLabel.setForeground(Theme.TEXT);
        dockedBox.setBackground(DOCKED_BACKGROUND);
        dockedBox.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(Theme.PRIMARY, 2),
                javax.swing.BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        dockedBox.add(dockedLabel, BorderLayout.CENTER);
        dockedBox.setAlignmentX(LEFT_ALIGNMENT);
        dockedBox.setVisible(false);
        details.add(form);
        details.add(javax.swing.Box.createVerticalStrut(4));
        details.add(dockedBox);
        details.add(messageLabel);
        details.add(javax.swing.Box.createVerticalStrut(6));
        details.add(buttons);
        noRoute.setAlignmentX(LEFT_ALIGNMENT);

        add(title, BorderLayout.NORTH);
        add(details, BorderLayout.CENTER);
        add(noRoute, BorderLayout.SOUTH);

        startButton.addActionListener(e -> act((id, version) -> voyages.start(id, version)));
        holdButton.addActionListener(e -> onHold());
        resumeButton.addActionListener(e -> recalculate());
        recalculateButton.addActionListener(e -> recalculate());
        editButton.addActionListener(e -> {
            if (voyage != null) {
                onEdit.accept(voyage);
            }
        });
        cancelButton.addActionListener(e -> cancelVoyage());
        show(null, null);
    }

    private static Voyage idOnly(int voyageId) {
        Voyage shell = new Voyage();
        shell.setVoyageId(voyageId);
        return shell;
    }

    /**
     * Shows a voyage, or nothing.
     *
     * @param shown the voyage, or {@code null}
     * @param routeMessage the last route message of the voyage, or {@code null}
     */
    public void show(Voyage shown, String routeMessage) {
        voyage = shown;
        details.setVisible(shown != null);
        if (shown == null) {
            title.setText("No voyage selected");
            noRoute.setVisible(false);
            setButtons(VoyageActions.NONE);
            return;
        }
        title.setText(DispatcherText.title(shown));
        showVesselTexts(shown);
        routeValue.setText(DispatcherText.origin(shown) + " → "
                + (shown.getDestination() == null ? "-" : shown.getDestination().getName()));
        departureValue.setText(DispatcherText.dateTime(shown.getDepartureTime()));
        distanceValue.setText(DispatcherText.distance(shown));
        etaValue.setText(DispatcherText.eta(shown));
        fuelValue.setText(DispatcherText.fuelCheck(shown));
        fuelValue.setForeground(DispatcherText.fuelShort(shown) ? Theme.ERROR : Theme.TEXT);
        String note = routeMessage;
        if ((note == null || note.isBlank()) && shown.getOverrideReason() != null) {
            note = "Overridden: " + shown.getOverrideReason();
        }
        message = note == null || note.isBlank() ? "" : note;
        messageLabel.setPlainText(message.isEmpty() ? " " : message);
        setButtons(VoyageActions.of(shown));
        boolean blocked = shown.getRouteStatus() == RouteStatus.NO_ROUTE && !DispatcherText.finished(shown);
        noRoute.setVisible(blocked);
        if (blocked) {
            noRoute.show(shown, routeMessage);
        }
        revalidate();
        repaint();
    }

    /** The status and location, which follow the map: at destination, waiting at a port, inside a zone. */
    private void showVesselTexts(Voyage shown) {
        MapSnapshot.VesselMark mark = markOf.apply(shown.getVessel().getVesselId());
        statusValue.setText(DispatcherText.status(shown, mark));
        statusValue.setForeground(DispatcherText.statusIsProblem(shown, mark) ? Theme.ERROR : Theme.TEXT);
        locationValue.setText(MapFormat.location(mark));
        locationValue.setForeground(MapFormat.locationWarns(mark) ? MapStyle.WARNING_TEXT : Theme.TEXT);
        String docked = DispatcherText.finished(shown) ? null : MapFormat.docked(mark);
        dockedText = docked;
        dockedLabel.setPlainText(docked == null ? " " : docked);
        dockedBox.setVisible(docked != null);
    }

    /** Shows the vessel's status and location again, for example when the map shows a new snapshot. */
    public void refreshVesselTexts() {
        if (voyage != null) {
            showVesselTexts(voyage);
        }
    }

    /** @return the text of the blue "docked" box, or {@code null} when it is hidden, for tests */
    String dockedText() {
        return dockedBox.isVisible() ? dockedText : null;
    }

    /** @return the status shown, for tests */
    String statusText() {
        return statusValue.getText();
    }

    private void setButtons(VoyageActions actions) {
        startButton.setEnabled(actions.start());
        holdButton.setEnabled(actions.hold());
        resumeButton.setEnabled(actions.resume());
        recalculateButton.setEnabled(actions.recalculate());
        editButton.setEnabled(actions.edit());
        cancelButton.setEnabled(actions.cancel());
    }

    /** A service call on the voyage shown, with the version the Dispatcher saw (FR-83). */
    private interface VersionedAction {
        void run(int voyageId, int version);
    }

    private void act(VersionedAction action) {
        if (voyage == null) {
            return;
        }
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        RecordAction.run(this, "voyage", () -> action.run(voyageId, version), () -> onChanged.accept(idOnly(voyageId)),
                () -> onChanged.accept(idOnly(voyageId)), () -> { });
    }

    /** Holds the selected voyage: the vessel keeps its position (FR-27). */
    public void onHold() {
        act((id, version) -> voyages.hold(id, version));
    }

    /**
     * Calculates the route again (FR-30). The result is shown under the details as a message: a held voyage
     * without a route stays held and the message gives the cause (FR-75); it is not an error.
     */
    private void recalculate() {
        if (voyage == null) {
            return;
        }
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        Background.run(() -> voyages.recalculate(voyageId, version), result -> {
            result.setRouteMessage(DispatcherText.recalculated(result));
            onChanged.accept(result);
        }, error -> {
            if (IncidentText.isStale(error)) {
                ErrorDialogs.showMessage(this, IncidentText.staleCopy("voyage"));
                onChanged.accept(idOnly(voyageId));
            } else {
                ErrorDialogs.show(this, error);
            }
        });
    }

    private void cancelVoyage() {
        if (voyage == null) {
            return;
        }
        if (UiKit.confirm(this, "Cancel " + DispatcherText.title(voyage) + "? This cannot be undone.", "Cancel voyage")) {
            act((id, version) -> voyages.cancel(id, version));
        }
    }

    /** @return the voyage shown, or {@code null}, for tests */
    Voyage voyage() {
        return voyage;
    }

    /** @return the no-route box, for tests */
    NoRoutePanel noRoute() {
        return noRoute;
    }

    /** @return the vessel location shown, for tests */
    String locationText() {
        return locationValue.getText();
    }

    /** @return the message under the details, for tests */
    String message() {
        return message;
    }

    /** Presses Resume, for tests. */
    void resume() {
        resumeButton.doClick();
    }

    /** Presses Edit, for tests. */
    void edit() {
        editButton.doClick();
    }

    /** @return the Start button, for tests */
    JButton startButton() {
        return startButton;
    }
}
