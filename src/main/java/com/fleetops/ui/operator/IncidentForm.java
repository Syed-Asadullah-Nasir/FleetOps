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

/** The "Report incident" card (FR-45): the type and severity of the incident and a description. */
public class IncidentForm extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient IncidentService incidents;
    private final transient Runnable onSent;
    private final JComboBox<Choice<IncidentType>> typeBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the type", IncidentType.values())));
    private final JComboBox<Choice<IncidentSeverity>> severityBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the severity", IncidentSeverity.values())));
    private final JTextArea description = new JTextArea(3, 24);
    private final JButton submitButton = UiKit.primary("Submit incident");
    private final JButton assistanceButton = UiKit.danger("Request assistance");
    private final JLabel result = new JLabel(" ");
    private final JLabel heading = UiKit.heading("Report incident");

    /** Creates the card. */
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

    void embed() {
        heading.setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    /** Turns the buttons on or off: they are off while the operator has no usable vessel (FR-85). */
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

    void showError(Throwable error) {
        ErrorDialogs.show(this, error);
    }

    JComboBox<Choice<IncidentType>> typeBox() {
        return typeBox;
    }

    JComboBox<Choice<IncidentSeverity>> severityBox() {
        return severityBox;
    }

    JTextArea description() {
        return description;
    }

    JButton submitButton() {
        return submitButton;
    }

    JButton assistanceButton() {
        return assistanceButton;
    }

    String resultText() {
        return result.getText();
    }
}
