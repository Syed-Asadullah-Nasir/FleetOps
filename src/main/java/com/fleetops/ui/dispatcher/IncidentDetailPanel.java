package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/**
 * The detail of the selected incident or help request in the Incidents tab: what was reported, its status, the
 * assignee of a help request and the current response. The Dispatcher answers with a response text (Respond),
 * sets one of the four statuses Open, Acknowledged, In Progress or Resolved (FR-50) and takes a help request
 * with "Assign to me". There is one response per record: a new one replaces the earlier one after a question;
 * follow-up messages go in the chat. Every status change is written to the audit log by the service (FR-52).
 */
public class IncidentDetailPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String NOTHING_SELECTED = "Select an incident or help request in the list.";

    private final transient IncidentService incidents;
    private final transient Runnable changed;
    private final transient Runnable reload;
    /** Shows the title. */
    private final JLabel title = UiKit.subheading("Details");
    /** Shows the facts. */
    private final WrappedLabel facts;
    /** The response text area. */
    private final JTextArea responseArea = new JTextArea(2, 30);
    /** The "Respond" button. */
    private final JButton respondButton = UiKit.primary("Respond");
    /** The "Assign to me" button. */
    private final JButton assignButton = UiKit.secondary("Assign to me");
    /** The status buttons. */
    private final Map<IncidentStatus, JButton> statusButtons = new EnumMap<>(IncidentStatus.class);
    private transient CaseRow row;
    /** Whether busy. */
    private boolean busy;

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param incidents the incident service
     * @param width the width of the text
     * @param changed called after an action worked, to reload the list and the map
     * @param reload called after a stale copy was refused, to reload the list (FR-83)
     */
    public IncidentDetailPanel(IncidentService incidents, int width, Runnable changed, Runnable reload) {
        super(new BorderLayout(0, 8));
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.changed = Objects.requireNonNull(changed, "changed");
        this.reload = Objects.requireNonNull(reload, "reload");
        setOpaque(false);
        facts = new WrappedLabel(NOTHING_SELECTED, width);

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(title, BorderLayout.NORTH);
        top.add(facts, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        responseArea.setLineWrap(true);
        responseArea.setWrapStyleWord(true);
        responseArea.setFont(Theme.font(java.awt.Font.PLAIN, Theme.FONT_SIZE));
        JScrollPane responseScroll = new JScrollPane(responseArea);
        responseScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        JLabel responseLabel = new JLabel("Response to the vessel");
        responseLabel.setForeground(Theme.TEXT_MUTED);
        responseLabel.setLabelFor(responseArea);
        JPanel response = new JPanel(new BorderLayout(0, 4));
        response.setOpaque(false);
        response.add(responseLabel, BorderLayout.NORTH);
        response.add(responseScroll, BorderLayout.CENTER);
        JPanel respondRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        respondRow.setOpaque(false);
        respondRow.add(respondButton);
        respondRow.add(javax.swing.Box.createHorizontalStrut(8));
        respondRow.add(assignButton);
        response.add(respondRow, BorderLayout.SOUTH);
        add(response, BorderLayout.CENTER);

        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        statusRow.setOpaque(false);
        JLabel statusLabel = new JLabel("Set status: ");
        statusLabel.setForeground(Theme.TEXT_MUTED);
        statusRow.add(statusLabel);
        for (IncidentStatus status : IncidentStatus.values()) {
            JButton button = UiKit.secondary(MapFormat.words(status));
            button.addActionListener(e -> onStatus(status));
            statusButtons.put(status, button);
            statusRow.add(button);
            statusRow.add(javax.swing.Box.createHorizontalStrut(6));
        }
        add(statusRow, BorderLayout.SOUTH);

        respondButton.addActionListener(e -> onRespond());
        assignButton.addActionListener(e -> onAssign());
        assignButton.setToolTipText("Only help requests can be assigned");
        showRecord(null);
    }

    /**
     * Shows a record, or nothing.
     *
     * @param selected the selected row, or {@code null}
     */
    public void showRecord(CaseRow selected) {
        boolean other = selected == null || !selected.sameRecord(row);
        row = selected;
        if (selected == null) {
            title.setText("Details");
            facts.setPlainText(NOTHING_SELECTED);
        } else {
            title.setText(selected.label() + " · " + DispatcherText.vessel(selected.vessel()));
            facts.setPlainText(describe(selected));
        }
        if (other) {
            responseArea.setText("");
        }
        updateButtons();
        revalidate();
    }

    private static String describe(CaseRow row) {
        StringBuilder text = new StringBuilder();
        text.append(MapFormat.words(row.type()));
        if (row.severity() != null) {
            text.append(" · severity ").append(IncidentText.severity(row));
        }
        text.append(" · ").append(MapFormat.words(row.status()));
        text.append("\nReported by ").append(IncidentText.person(row.reportedBy())).append(", ")
                .append(DispatcherText.dateTime(row.created()));
        if (row.closed() != null) {
            text.append("\nResolved ").append(DispatcherText.dateTime(row.closed()));
        }
        if (row.kind() == CaseRow.Kind.HELP_REQUEST) {
            text.append("\nAssigned to: ").append(IncidentText.assignee(row));
            if (row.linkedIncident() != null) {
                text.append(" · belongs to Incident #").append(row.linkedIncident());
            }
        }
        if (row.description() != null) {
            text.append("\n\"").append(row.description()).append('"');
        }
        text.append("\nResponse: ").append(row.response() == null || row.response().isBlank() ? "none yet" : row.response());
        return text.toString();
    }

    private void updateButtons() {
        respondButton.setEnabled(!busy && CaseActions.canRespond(row));
        responseArea.setEnabled(CaseActions.canRespond(row));
        assignButton.setEnabled(!busy && CaseActions.canAssign(row));
        assignButton.setVisible(row == null || row.kind() == CaseRow.Kind.HELP_REQUEST);
        statusButtons.forEach((status, button) -> button.setEnabled(!busy && CaseActions.canSetStatus(row, status)));
    }

    /** Puts the cursor in the response field, for {@code DispatcherDashboard.respondToIncident}. */
    public void focusResponse() {
        responseArea.requestFocusInWindow();
    }

    /** Sends the typed response; an earlier response is replaced only after a question (FR-50). */
    public void onRespond() {
        CaseRow current = row;
        if (current == null) {
            return;
        }
        String text = responseArea.getText();
        if (current.response() != null && !current.response().isBlank()
                && !UiKit.confirm(this, IncidentText.REPLACE_RESPONSE, "Replace")) {
            return;
        }
        act(current, () -> current.kind() == CaseRow.Kind.INCIDENT
                ? incidents.respondToIncident(current.id(), current.version(), text)
                : incidents.respondToRequest(current.id(), current.version(), text), true);
    }

    /**
     * Sets the status of the record (FR-50).
     *
     * @param status the new status
     */
    public void onStatus(IncidentStatus status) {
        CaseRow current = row;
        if (current == null) {
            return;
        }
        act(current, () -> current.kind() == CaseRow.Kind.INCIDENT
                ? incidents.updateIncidentStatus(current.id(), current.version(), status)
                : incidents.updateRequestStatus(current.id(), current.version(), status), false);
    }

    /** Assigns the help request to the logged-in Dispatcher. */
    public void onAssign() {
        CaseRow current = row;
        if (current == null || current.kind() != CaseRow.Kind.HELP_REQUEST) {
            return;
        }
        act(current, () -> incidents.assignToMe(current.id(), current.version()), false);
    }

    private void act(CaseRow current, Supplier<Object> call, boolean clearResponse) {
        if (busy) {
            return;
        }
        busy = true;
        updateButtons();
        String what = current.kind() == CaseRow.Kind.INCIDENT ? "incident" : "help request";
        RecordAction.run(this, what, call::get, () -> {
            if (clearResponse) {
                responseArea.setText("");
            }
            changed.run();
        }, reload, () -> {
            busy = false;
            updateButtons();
        });
    }

    /** @return the response field, for tests */
    JTextArea responseArea() {
        return responseArea;
    }

    /** @return the Respond button, for tests */
    JButton respondButton() {
        return respondButton;
    }

    /** @return the Assign to me button, for tests */
    JButton assignButton() {
        return assignButton;
    }

    /**
     * @param status a status
     * @return its button, for tests
     */
    JButton statusButton(IncidentStatus status) {
        return statusButtons.get(status);
    }
}
