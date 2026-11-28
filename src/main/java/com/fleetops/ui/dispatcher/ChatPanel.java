package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.ChatMessage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.event.HierarchyEvent;
import java.util.List;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * The Dispatcher's chat with the vessel of the selected incident or help request (FR-48). It shows the stored
 * messages with sender and time, by default those of the selected record and, with "Show all messages of this
 * vessel", the whole vessel history. A new message is linked to the selected record. New messages from the
 * Vessel Operator appear without reloading: the panel listens for {@code CHAT_MESSAGE} events about its vessel
 * while it is on screen.
 */
public class ChatPanel extends JPanel implements FleetEventListener {

    private static final long serialVersionUID = 1L;
    private static final String NOTHING_SELECTED = "Select an incident or help request to chat with its vessel.";

    private final transient ChatService chat;
    private final transient FleetEventPublisher events;
    /** Shows the title. */
    private final JLabel title = UiKit.subheading("Chat");
    /** The chat messages shown in the list. */
    private final DefaultListModel<ChatMessage> messages = new DefaultListModel<>();
    /** The message list. */
    private final JList<ChatMessage> messageList = new JList<>(messages);
    /** Shows the empty. */
    private final JLabel empty = new JLabel(NOTHING_SELECTED);
    /** The "Show all messages of this vessel" check box. */
    private final JCheckBox allBox = new JCheckBox("Show all messages of this vessel");
    /** The input text field. */
    private final JTextField inputField = new JTextField();
    /** The "Send" button. */
    private final JButton sendButton = UiKit.primary("Send");
    private transient volatile CaseRow row;
    private transient List<ChatMessage> history = List.of();
    /** Whether subscribed. */
    private boolean subscribed;

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param chat the chat service
     * @param events where new messages are announced; {@code null} for tests
     */
    public ChatPanel(ChatService chat, FleetEventPublisher events) {
        super(new BorderLayout(0, 8));
        this.chat = Objects.requireNonNull(chat, "chat");
        this.events = events;
        setOpaque(true);
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                new EmptyBorder(10, 12, 10, 12)));

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.add(title, BorderLayout.CENTER);
        allBox.setOpaque(false);
        top.add(allBox, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        messageList.setCellRenderer(new MessageRenderer());
        messageList.setFocusable(false);
        // The cells wrap to the list width; forget the cached heights when the width changes.
        messageList.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                messageList.setFixedCellHeight(10);
                messageList.setFixedCellHeight(-1);
            }
        });
        empty.setForeground(Theme.TEXT_MUTED);
        empty.setHorizontalAlignment(JLabel.CENTER);
        JScrollPane scroll = new JScrollPane(messageList);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel centre = new JPanel(new BorderLayout());
        centre.setOpaque(false);
        centre.add(scroll, BorderLayout.CENTER);
        centre.add(empty, BorderLayout.NORTH);
        add(centre, BorderLayout.CENTER);

        JPanel input = new JPanel(new BorderLayout(8, 0));
        input.setOpaque(false);
        input.add(inputField, BorderLayout.CENTER);
        input.add(sendButton, BorderLayout.EAST);
        add(input, BorderLayout.SOUTH);

        allBox.addActionListener(e -> showMessages());
        sendButton.addActionListener(e -> onSend());
        inputField.addActionListener(e -> onSend());
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                follow(isShowing());
            }
        });
        showRecord(null);
    }

    private void follow(boolean showing) {
        if (events == null || showing == subscribed) {
            return;
        }
        subscribed = showing;
        if (showing) {
            events.subscribe(this);
        } else {
            events.unsubscribe(this);
        }
    }

    /**
     * Opens the chat of a record's vessel and loads its history, or closes it.
     *
     * @param selected the selected incident or help request, or {@code null}
     */
    public void showRecord(CaseRow selected) {
        boolean sameVessel = row != null && selected != null && row.vessel().getVesselId() == selected.vessel().getVesselId();
        row = selected;
        if (selected == null) {
            history = List.of();
            title.setText("Chat");
            showMessages();
            return;
        }
        title.setText("Chat with " + DispatcherText.vessel(selected.vessel()) + " · " + selected.label());
        if (!sameVessel) {
            history = List.of();
        }
        showMessages();
        reload();
    }

    /** Loads the messages of the open vessel in the background (FR-48). */
    public void reload() {
        CaseRow current = row;
        if (current == null) {
            return;
        }
        int vesselId = current.vessel().getVesselId();
        UiKit.run(this, () -> chat.history(vesselId), list -> {
            if (row != null && row.vessel().getVesselId() == vesselId) {
                history = list;
                showMessages();
            }
        });
    }

    private void showMessages() {
        CaseRow current = row;
        List<ChatMessage> shown = current == null ? List.of() : ChatThread.select(history, current, allBox.isSelected());
        messages.clear();
        shown.forEach(messages::addElement);
        if (!shown.isEmpty()) {
            messageList.ensureIndexIsVisible(shown.size() - 1);
        }
        empty.setText(current == null ? NOTHING_SELECTED : "No messages yet.");
        empty.setVisible(shown.isEmpty());
        boolean open = current != null;
        inputField.setEnabled(open);
        sendButton.setEnabled(open);
        allBox.setEnabled(open);
    }

    /** Sends the typed message to the vessel, linked to the selected record (FR-48). */
    public void onSend() {
        CaseRow current = row;
        String text = inputField.getText();
        if (current == null || text.isBlank()) {
            return;
        }
        Integer incidentId = current.kind() == CaseRow.Kind.INCIDENT ? current.id() : null;
        Integer requestId = current.kind() == CaseRow.Kind.HELP_REQUEST ? current.id() : null;
        sendButton.setEnabled(false);
        UiKit.run(this, () -> chat.send(current.vessel().getVesselId(), text, incidentId, requestId), sent -> {
            inputField.setText("");
            reload();
        }, () -> sendButton.setEnabled(row != null));
    }

    /**
     * Reloads the history when a message about the open vessel arrives. Called by the publisher on any thread.
     *
     * @param fleetEvent the event
     */
    @Override
    public void onEvent(FleetEvent fleetEvent) {
        CaseRow current = row;
        if (current != null && ChatThread.concerns(fleetEvent, current.vessel().getVesselId())) {
            SwingUtilities.invokeLater(this::reload);
        }
    }

    /** @return the shown messages, for tests */
    List<ChatMessage> shownMessages() {
        List<ChatMessage> list = new java.util.ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            list.add(messages.get(i));
        }
        return list;
    }

    /** @return the "Show all messages of this vessel" check box, for tests */
    JCheckBox allBox() {
        return allBox;
    }

    /** @return the input field, for tests */
    JTextField inputField() {
        return inputField;
    }

    /** One message: time, sender and, for the whole history, the record; then the wrapped text. */
    private final class MessageRenderer implements ListCellRenderer<ChatMessage> {

        @Override
        public Component getListCellRendererComponent(JList<? extends ChatMessage> list, ChatMessage message, int index,
                boolean selected, boolean focus) {
            JPanel cell = new JPanel(new BorderLayout(0, 2));
            boolean fromDispatcher = message.getSender() != null
                    && message.getSender().getRole() == com.fleetops.domain.enums.Role.DISPATCHER;
            cell.setBackground(fromDispatcher ? new java.awt.Color(0xEE, 0xF4, 0xFC) : Theme.SURFACE);
            cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                    new EmptyBorder(6, 8, 6, 8)));
            JLabel heading = new JLabel(IncidentText.chatHeading(message, allBox.isSelected()));
            heading.setFont(Theme.font(Font.PLAIN, Theme.FONT_SIZE - 1));
            heading.setForeground(Theme.TEXT_MUTED);
            int width = Math.max(200, list.getWidth() - 24);
            WrappedLabel body = new WrappedLabel(message.getBody(), width);
            body.setForeground(Theme.TEXT);
            cell.add(heading, BorderLayout.NORTH);
            cell.add(body, BorderLayout.CENTER);
            return cell;
        }
    }
}
