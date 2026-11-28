package com.fleetops.ui.operator;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ConfirmationRequiredException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.map.MapFormat;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;

/**
 * The "Update voyage progress" card (FR-58): the vessel's position, speed, remaining fuel and voyage status. The
 * position is never typed: it is the vessel's current position or a point the operator clicks on the map (FR-17,
 * FR-23 pattern); the console turns the map's pick mode on and off through {@code pickMode} and passes the clicked
 * point back with {@link #setPosition(GeoPoint)}. The values are validated by {@link VoyageService} (NFR-09,
 * FR-71, FR-80); a jump the vessel could hardly have made is put to the operator and sent again confirmed. The
 * call runs in the background (NFR-03).
 */
public class ProgressPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient VoyageService voyages;
    private final transient Consumer<Boolean> pickMode;
    private final transient Runnable onSaved;
    /** The position label. */
    private final JLabel positionValue = new JLabel("-");
    /** The "Pick on map" toggle button. */
    private final JToggleButton pickButton = new JToggleButton("Pick on map");
    /** The "Use current position" button. */
    private final JButton currentButton = UiKit.secondary("Use current position");
    /** The speed text field. */
    private final JTextField speedField = new JTextField(8);
    /** The fuel text field. */
    private final JTextField fuelField = new JTextField(8);
    /** The status combo box. */
    private final JComboBox<ProgressRequest.StatusChoice> statusBox = new JComboBox<>(ProgressRequest.StatusChoice.values());
    /** The "Submit progress update" button. */
    private final JButton submitButton = UiKit.primary("Submit progress update");
    /** Shows the result. */
    private final JLabel result = new JLabel(" ");
    /** Shows the heading. */
    private final JLabel heading = UiKit.heading("Update voyage progress");
    private transient GeoPoint position;
    private transient GeoPoint current;
    /** Whether the operator changed the form since it was filled from the vessel; a reload then leaves it alone. */
    private boolean edited;
    /** Whether filling. */
    private boolean filling;

    /**
     * Creates the card. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param pickMode called with {@code true} when the operator wants to click the position on the map and with
     *        {@code false} when picking ends without a click
     * @param onSaved called on the Swing thread after the update was saved, so the screen can reload
     */
    public ProgressPanel(VoyageService voyages, Consumer<Boolean> pickMode, Runnable onSaved) {
        super(new BorderLayout(0, 8));
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.pickMode = Objects.requireNonNull(pickMode, "pickMode");
        this.onSaved = Objects.requireNonNull(onSaved, "onSaved");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));

        JPanel positionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        positionRow.setOpaque(false);
        positionRow.add(positionValue);
        positionRow.add(pickButton);
        positionRow.add(currentButton);

        // a low form: the position on one line, the three short values on the next
        FieldRows form = new FieldRows()
                .row("Position", positionRow)
                .row("Speed (kn)", speedField, "Remaining fuel (t)", fuelField, "Voyage status", statusBox);
        JPanel south = new JPanel(new BorderLayout(8, 0));
        south.setOpaque(false);
        south.add(result, BorderLayout.CENTER);
        south.add(submitButton, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
        add(form.atTop(), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        javax.swing.event.DocumentListener typing = new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                typed();
            }
        };
        speedField.getDocument().addDocumentListener(typing);
        fuelField.getDocument().addDocumentListener(typing);
        pickButton.addActionListener(e -> this.pickMode.accept(pickButton.isSelected()));
        currentButton.addActionListener(e -> useCurrentPosition());
        submitButton.addActionListener(e -> submit());
        setEnabledActions(false);
    }

    /**
     * Fills the form from the vessel: its position, speed and fuel, and keeps them as the starting values. The
     * form is only refilled when the operator has not started typing, so a reload caused by an event never wipes
     * what is being typed.
     *
     * @param vessel the assigned vessel, or {@code null} while there is none
     * @param force {@code true} to refill even if the operator typed something (after a successful update)
     */
    public void showVessel(Vessel vessel, boolean force) {
        setEnabledActions(vessel != null);
        if (vessel == null) {
            return;
        }
        current = vessel.getPosition();
        if (force || !edited) {
            filling = true;
            try {
                setPosition(current);
                speedField.setText(UiKit.plain(vessel.getSpeedKnots()));
                fuelField.setText(UiKit.plain(vessel.getFuelCurrentT()));
            } finally {
                filling = false;
            }
            edited = false;
        }
    }

    /**
     * Sets the position, for example the point the operator clicked on the map. Ends picking.
     *
     * @param point the position, or {@code null} for none
     */
    public void setPosition(GeoPoint point) {
        position = point;
        edited = edited || !filling;
        pickButton.setSelected(false);
        positionValue.setText(point == null ? "Not chosen yet"
                : MapFormat.position(point) + (point.equals(current) ? "  (current position)" : "  (clicked)"));
    }

    private void typed() {
        if (!filling) {
            edited = true;
        }
    }

    private void useCurrentPosition() {
        pickMode.accept(false);
        setPosition(current);
    }

    private void setEnabledActions(boolean enabled) {
        for (java.awt.Component component : new java.awt.Component[] {pickButton, currentButton, speedField, fuelField,
            statusBox, submitButton}) {
            component.setEnabled(enabled);
        }
    }

    /**
     * Shows the form as a tab of {@link ActionsPanel}: without its own heading and frame, because the tab names it.
     */
    void embed() {
        heading.setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    /**
     * Ends picking on the map without choosing a position, for example when the operator leaves the page with the
     * map; the position chosen before stays.
     */
    public void cancelPicking() {
        pickButton.setSelected(false);
    }

    /** Reads the form and sends the update (FR-58). */
    public void submit() {
        ProgressRequest request;
        try {
            request = ProgressRequest.parse(position, speedField.getText(), fuelField.getText(),
                    (ProgressRequest.StatusChoice) statusBox.getSelectedItem());
        } catch (ValidationException e) {
            showError(e);
            return;
        }
        send(request, false);
    }

    private void send(ProgressRequest request, boolean confirmed) {
        submitButton.setEnabled(false);
        result.setText(" ");
        Background.run(() -> voyages.updateProgress(request.position(), request.speedKnots(), request.fuelT(),
                request.status(), confirmed), saved -> {
                    submitButton.setEnabled(true);
                    showResult(OperatorText.progressSent(), Theme.TEXT_MUTED);
                    showVessel(saved, true);
                    onSaved.run();
                }, error -> {
                    submitButton.setEnabled(true);
                    if (error instanceof ConfirmationRequiredException jump) {
                        if (confirmJump(jump.getMessage())) {
                            send(request, true);
                        }
                    } else {
                        showError(error);
                    }
                });
    }

    /**
     * Asks the operator to confirm a position the vessel could hardly have reached (FR-80). Overridden in tests.
     *
     * @param message the service's explanation
     * @return {@code true} if the operator confirms
     */
    boolean confirmJump(String message) {
        return UiKit.confirm(this, message, "Yes, the position is correct");
    }

    /**
     * Shows a problem in plain words (NFR-06, NFR-28). Overridden in tests.
     *
     * @param error what went wrong
     */
    void showError(Throwable error) {
        ErrorDialogs.show(this, error);
    }

    private void showResult(String text, java.awt.Color colour) {
        result.setText(text);
        result.setForeground(colour);
    }

    /** @return the speed field, for tests */
    JTextField speedField() {
        return speedField;
    }

    /** @return the fuel field, for tests */
    JTextField fuelField() {
        return fuelField;
    }

    /** @return the voyage status choice, for tests */
    JComboBox<ProgressRequest.StatusChoice> statusBox() {
        return statusBox;
    }

    /** @return the submit button, for tests */
    JButton submitButton() {
        return submitButton;
    }

    /** @return the "Pick on map" button, for tests */
    JToggleButton pickButton() {
        return pickButton;
    }

    /** @return the "Use current position" button, for tests */
    JButton currentButton() {
        return currentButton;
    }

    /** @return the text under the submit button, for tests */
    String resultText() {
        return result.getText();
    }

    /** @return the position text, for tests */
    String positionText() {
        return positionValue.getText();
    }

    /** @return the chosen position, for tests */
    GeoPoint position() {
        return position;
    }
}
