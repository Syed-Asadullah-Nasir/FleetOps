package com.fleetops.ui.operator;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.Incident;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.dispatcher.Choice;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.Objects;
import java.util.Vector;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/**
 * The "Report incident" card (FR-45): the type and severity of the incident and a description. The vessel, its
 * position, the time and the active voyage are added by the system, never taken from the form (NFR-11). The
 * types and severities are the ones of the database schema (not the alert scale). The call runs in the
 * background (NFR-03); the service checks that the choices and the description are given (NFR-09). The card also
 * holds the "Request assistance" button, as in the mockup, which opens the help request form.
 */
public class IncidentForm extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient IncidentService incidents;
    private final transient Runnable onSent;
    /** The type combo box. */
    private final JComboBox<Choice<IncidentType>> typeBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the type", IncidentType.values())));
    /** The severity combo box. */
    private final JComboBox<Choice<IncidentSeverity>> severityBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the severity", IncidentSeverity.values())));
    /** The description text area. */
    private final JTextArea description = new JTextArea(3, 24);
    /** The "Submit incident" button. */
    private final JButton submitButton = UiKit.primary("Submit incident");
    /** The "Request assistance" button. */
    private final JButton assistanceButton = UiKit.danger("Request assistance");
    /** Shows the result. */
    private final JLabel result = new JLabel(" ");
    /** Shows the heading. */
    private final JLabel heading = UiKit.heading("Report incident");

    /**
     * Creates the card. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param onSent called on the Swing thread after the incident was saved, so the screen reloads its lists
     * @param onRequestAssistance called when the operator wants to send a help request
     */
    public IncidentForm(IncidentService incidents, Runnable onSent, Runnable onRequestAssistance) {
        super(new BorderLayout(0, 8));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.onSent = Objects.requireNonNull(onSent, "onSent");
        Objects.requireNonNull(onRequestAssistance, "onRequestAssistance");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        JScrollPane descriptionScroll = new JScrollPane(description);
        descriptionScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        // three lines, also when the card is short (a compact row would otherwise squeeze it to one)
        descriptionScroll.setMinimumSize(new java.awt.Dimension(200, 62));
        descriptionScroll.setPreferredSize(new java.awt.Dimension(300, 62));

        FieldRows form = new FieldRows()
                .row("Incident type", typeBox, "Severity", severityBox)
                .row("Description", descriptionScroll);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        buttons.setOpaque(false);
        buttons.add(submitButton);
        buttons.add(assistanceButton);
        JPanel south = new JPanel(new BorderLayout(8, 0));
        south.setOpaque(false);
        south.add(result, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
        add(form.atTop(), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        submitButton.addActionListener(e -> submit());
        assistanceButton.addActionListener(e -> onRequestAssistance.run());
        setActionsEnabled(false);
    }

    /**
     * Shows the form as a tab of {@link ActionsPanel}: without its own heading and frame, because the tab names it.
     */
    void embed() {
        heading.setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    /**
     * Turns the buttons on or off: they are off while the operator has no usable vessel (FR-85).
     *
     * @param enabled whether the form can be used
     */
    public void setActionsEnabled(boolean enabled) {
        for (java.awt.Component component : List.of(typeBox, severityBox, description, submitButton, assistanceButton)) {
            component.setEnabled(enabled);
        }
    }

    /** Sends the incident (FR-45). */
    public void submit() {
        Choice<IncidentType> type = typeBox.getItemAt(typeBox.getSelectedIndex());
        Choice<IncidentSeverity> severity = severityBox.getItemAt(severityBox.getSelectedIndex());
        Incident draft = ReportDrafts.incident(type == null ? null : type.value(),
                severity == null ? null : severity.value(), description.getText());
        submitButton.setEnabled(false);
        result.setText(" ");
        Background.run(() -> incidents.reportIncident(draft), saved -> {
            submitButton.setEnabled(true);
            typeBox.setSelectedIndex(0);
            severityBox.setSelectedIndex(0);
            description.setText("");
            result.setText(OperatorText.incidentSent(saved));
            result.setForeground(Theme.TEXT_MUTED);
            onSent.run();
        }, error -> {
            submitButton.setEnabled(true);
            showError(error);
        });
    }

    /**
     * Shows a problem in plain words (NFR-06, NFR-28). Overridden in tests.
     *
     * @param error what went wrong
     */
    void showError(Throwable error) {
        ErrorDialogs.show(this, error);
    }

    /** @return the type choice, for tests */
    JComboBox<Choice<IncidentType>> typeBox() {
        return typeBox;
    }

    /** @return the severity choice, for tests */
    JComboBox<Choice<IncidentSeverity>> severityBox() {
        return severityBox;
    }

    /** @return the description field, for tests */
    JTextArea description() {
        return description;
    }

    /** @return the submit button, for tests */
    JButton submitButton() {
        return submitButton;
    }

    /** @return the "Request assistance" button, for tests */
    JButton assistanceButton() {
        return assistanceButton;
    }

    /** @return the text under the buttons, for tests */
    String resultText() {
        return result.getText();
    }
}
