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
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/**
 * The "Request assistance" form (FR-46): the kind of help, the incident of the vessel it belongs to (optional)
 * and a note for the Dispatcher (optional). The help request has no description column, so the note is sent as
 * the first chat message linked to the request (FR-48, see {@link AssistanceFlow}); the Dispatcher reads it in the
 * chat when the request is selected. The kinds of help are the ones of the database schema. The vessel and the
 * operator come from the account, never from the form (NFR-11). The call runs in the background (NFR-03).
 */
public class AssistanceForm extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient IncidentService incidents;
    private final transient ChatService chat;
    private final transient Consumer<AssistanceRequest> onSent;
    private final JComboBox<Choice<AssistanceType>> typeBox =
            new JComboBox<>(new Vector<>(Choice.ofEnum("Choose the kind of help", AssistanceType.values())));
    private final JComboBox<Choice<Incident>> incidentBox;
    private final JTextArea note = new JTextArea(4, 28);
    private final JButton sendButton = UiKit.danger("Send request");
    private final JButton cancelButton = UiKit.secondary("Cancel");

    /**
     * Creates the form. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param chat the chat service, for the note
     * @param ownIncidents the incidents of the operator's vessel; the ones not resolved can be linked
     * @param onSent called on the Swing thread with the saved request
     * @param onCancel called when the operator cancels
     */
    public AssistanceForm(IncidentService incidents, ChatService chat, List<Incident> ownIncidents,
            Consumer<AssistanceRequest> onSent, Runnable onCancel) {
        super(new BorderLayout(0, 8));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.chat = Objects.requireNonNull(chat, "chat");
        this.onSent = Objects.requireNonNull(onSent, "onSent");
        Objects.requireNonNull(onCancel, "onCancel");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        List<Choice<Incident>> linkable = new ArrayList<>();
        linkable.add(new Choice<>("No incident", null));
        for (Incident incident : ownIncidents) {
            if (incident.getStatus() != IncidentStatus.RESOLVED) {
                linkable.add(new Choice<>(OperatorText.incidentChoice(incident), incident));
            }
        }
        incidentBox = new JComboBox<>(new Vector<>(linkable));
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        JScrollPane noteScroll = new JScrollPane(note);
        noteScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));

        UiKit.Form form = new UiKit.Form()
                .add("Kind of help", typeBox)
                .add("Related incident", incidentBox)
                .add("Note (optional)", noteScroll)
                .wide(UiKit.hint("The note is sent to the Dispatcher as the first message of your request, in the chat.",
                        UiKit.TEXT_WIDTH));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(sendButton);
        add(UiKit.heading("Request assistance"), BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> send());
        cancelButton.addActionListener(e -> onCancel.run());
    }

    /** Sends the request and its note (FR-46, FR-48). */
    public void send() {
        Choice<AssistanceType> type = (Choice<AssistanceType>) typeBox.getSelectedItem();
        Choice<Incident> linked = (Choice<Incident>) incidentBox.getSelectedItem();
        AssistanceType kind = type == null ? null : type.value();
        Incident incident = linked == null ? null : linked.value();
        String text = note.getText();
        sendButton.setEnabled(false);
        Background.run(() -> AssistanceFlow.submit(incidents, chat, kind, incident, text), saved -> {
            sendButton.setEnabled(true);
            onSent.accept(saved);
        }, error -> {
            sendButton.setEnabled(true);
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

    /** @return the cancel button, for tests */
    JButton cancelButton() {
        return cancelButton;
    }
}
