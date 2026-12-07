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

/** The "Update voyage progress" card (FR-58): the vessel's position, speed, remaining fuel and voyage status. */
public class ProgressPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient VoyageService voyages;
    private final transient Consumer<Boolean> pickMode;
    private final transient Runnable onSaved;
    private final JLabel positionValue = new JLabel("-");
    private final JToggleButton pickButton = new JToggleButton("Pick on map");
    private final JButton currentButton = UiKit.secondary("Use current position");
    private final JTextField speedField = new JTextField(8);
    private final JTextField fuelField = new JTextField(8);
    private final JComboBox<ProgressRequest.StatusChoice> statusBox = new JComboBox<>(ProgressRequest.StatusChoice.values());
    private final JButton submitButton = UiKit.primary("Submit progress update");
    private final JLabel result = new JLabel(" ");
    private final JLabel heading = UiKit.heading("Update voyage progress");
    private transient GeoPoint position;
    private transient GeoPoint current;
    private boolean edited;
    private boolean filling;

    /** Creates the card. */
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

    /** Fills the form from the vessel: its position, speed and fuel, and keeps them as the starting values. */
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

    /** Sets the position, for example the point the operator clicked on the map. */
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

    void embed() {
        heading.setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    /** Ends picking on the map without choosing a position. */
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

    boolean confirmJump(String message) {
        return UiKit.confirm(this, message, "Yes, the position is correct");
    }

    void showError(Throwable error) {
        ErrorDialogs.show(this, error);
    }

    private void showResult(String text, java.awt.Color colour) {
        result.setText(text);
        result.setForeground(colour);
    }

    JTextField speedField() {
        return speedField;
    }

    JTextField fuelField() {
        return fuelField;
    }

    JComboBox<ProgressRequest.StatusChoice> statusBox() {
        return statusBox;
    }

    JButton submitButton() {
        return submitButton;
    }

    JToggleButton pickButton() {
        return pickButton;
    }

    JButton currentButton() {
        return currentButton;
    }

    String resultText() {
        return result.getText();
    }

    String positionText() {
        return positionValue.getText();
    }

    GeoPoint position() {
        return position;
    }
}
