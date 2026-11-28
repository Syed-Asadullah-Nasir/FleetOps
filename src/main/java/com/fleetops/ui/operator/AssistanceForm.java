package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.dispatcher.Choice;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Vector;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/**
 * The "Request assistance" form (FR-46): the kind of help, the incident of the vessel it belongs to (optional)
 * and a note for the Dispatcher (optional). The help request has no description column, so the note is sent as
 * the first chat message linked to the request (FR-48, see {@link AssistanceFlow}); the Dispatcher reads it in the
 * chat when the request is selected. The kinds of help are the ones of the database schema. The vessel and the
 * operator come from the account, never from the form (NFR-11). The call runs in the background (NFR-03). It is a
 * tab of {@link ActionsPanel}; the incidents it offers are refreshed each time the tab is opened.
 */
public class AssistanceForm extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String NO_INCIDENT = "No incident";

    private final transient IncidentService incidents;
    private final transient ChatService chat;
    private final transient Consumer<AssistanceRequest> onSent;
    private final transient Runnable onClear;
    /** Shows the heading. */
    private final JLabel heading = UiKit.heading("Request assistance");
    /** The type combo box. */
    private final JComboBox<Choice<AssistanceType>> typeBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the kind of help", AssistanceType.values())));
    /** The incident combo box. */
    private final JComboBox<Choice<Incident>> incidentBox = new JComboBox<>();
    /** The note text area. */
    private final JTextArea note = new JTextArea(3, 28);
    /** The "Send request" button. */
    private final JButton sendButton = UiKit.danger("Send request");
    /** The "Clear" button. */
    private final JButton clearButton = UiKit.secondary("Clear");
    /** Shows the result. */
    private final JLabel result = new JLabel(" ");

    /**
     * Creates the form. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param chat the chat service, for the note
     * @param ownIncidents the incidents of the operator's vessel; the ones not resolved can be linked
     * @param onSent called on the Swing thread with the saved request
     * @param onClear called after the operator cleared the form
     */
    public AssistanceForm(IncidentService incidents, ChatService chat, List<Incident> ownIncidents,
            Consumer<AssistanceRequest> onSent, Runnable onClear) {
        super(new BorderLayout(0, 8));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.chat = Objects.requireNonNull(chat, "chat");
        this.onSent = Objects.requireNonNull(onSent, "onSent");
        this.onClear = Objects.requireNonNull(onClear, "onClear");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        setOwnIncidents(ownIncidents);
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        JScrollPane noteScroll = new JScrollPane(note);
        noteScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        // three lines, also when the card is short (a compact row would otherwise squeeze it to one)
        noteScroll.setMinimumSize(new java.awt.Dimension(200, 62));
        noteScroll.setPreferredSize(new java.awt.Dimension(300, 62));

        FieldRows form = new FieldRows()
                .row("Kind of help", typeBox, "Related incident", incidentBox)
                .row("Note (optional)", noteScroll)
                .wide(UiKit.hint("The note is sent to the Dispatcher as the first message of your request, in the chat.",
                        2 * UiKit.TEXT_WIDTH));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(clearButton);
        buttons.add(sendButton);
        JPanel south = new JPanel(new BorderLayout(8, 0));
        south.setOpaque(false);
        south.add(result, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
        add(form.atTop(), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> send());
        clearButton.addActionListener(e -> {
            clearFields();
            result.setText(" ");
            this.onClear.run();
        });
    }

    /**
     * Shows the form as a tab: without its own heading and frame, because the tab already names it.
     */
    void embed() {
        heading.setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
    }

    /**
     * Offers the incidents of the operator's vessel that are not resolved, keeping the chosen one if it is still
     * there.
     *
     * @param ownIncidents the incidents of the vessel
     */
    public void setOwnIncidents(List<Incident> ownIncidents) {
        Choice<?> before = (Choice<?>) incidentBox.getSelectedItem();
        Integer keep = before == null || before.value() == null ? null : ((Incident) before.value()).getIncidentId();
        List<Choice<Incident>> linkable = new ArrayList<>();
        linkable.add(new Choice<>(NO_INCIDENT, null));
        int selected = 0;
        for (Incident incident : ownIncidents) {
            if (incident.getStatus() != IncidentStatus.RESOLVED) {
                if (keep != null && keep == incident.getIncidentId()) {
                    selected = linkable.size();
                }
                linkable.add(new Choice<>(OperatorText.incidentChoice(incident), incident));
            }
        }
        incidentBox.setModel(new DefaultComboBoxModel<>(new Vector<>(linkable)));
        incidentBox.setSelectedIndex(selected);
    }

    /**
     * Turns the form on or off: it is off while the operator has no usable vessel (FR-85).
     *
     * @param enabled whether the form can be used
     */
    public void setActionsEnabled(boolean enabled) {
        for (java.awt.Component component : List.of(typeBox, incidentBox, note, sendButton, clearButton)) {
            component.setEnabled(enabled);
        }
    }

    /** Sends the request and its note (FR-46, FR-48). */
    public void send() {
        Choice<AssistanceType> type = typeBox.getItemAt(typeBox.getSelectedIndex());
        Choice<Incident> linked = incidentBox.getItemAt(incidentBox.getSelectedIndex());
        AssistanceType kind = type == null ? null : type.value();
        Incident incident = linked == null ? null : linked.value();
        String text = note.getText();
        sendButton.setEnabled(false);
        result.setText(" ");
        Background.run(() -> AssistanceFlow.submit(incidents, chat, kind, incident, text), saved -> {
            sendButton.setEnabled(true);
            clearFields();
            result.setText(OperatorText.requestSent(saved));
            result.setForeground(Theme.TEXT_MUTED);
            onSent.accept(saved);
        }, error -> {
            sendButton.setEnabled(true);
            showError(error);
        });
    }

    private void clearFields() {
        typeBox.setSelectedIndex(0);
        if (incidentBox.getItemCount() > 0) {
            incidentBox.setSelectedIndex(0);
        }
        note.setText("");
    }

    /**
     * Shows a problem in plain words (NFR-06, NFR-28). Overridden in tests.
     *
     * @param error what went wrong
     */
    void showError(Throwable error) {
        ErrorDialogs.show(this, error);
    }

    /** @return the kind of help choice, for tests */
    JComboBox<Choice<AssistanceType>> typeBox() {
        return typeBox;
    }

    /** @return the related incident choice, for tests */
    JComboBox<Choice<Incident>> incidentBox() {
        return incidentBox;
    }

    /** @return the note field, for tests */
    JTextArea note() {
        return note;
    }

    /** @return the send button, for tests */
    JButton sendButton() {
        return sendButton;
    }

    /** @return the clear button, for tests */
    JButton cancelButton() {
        return clearButton;
    }

    /** @return the text next to the buttons, for tests */
    String resultText() {
        return result.getText();
    }
}
