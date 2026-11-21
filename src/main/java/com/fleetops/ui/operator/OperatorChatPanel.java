package com.fleetops.ui.operator;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.ChatService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.ChatThread;
import com.fleetops.ui.dispatcher.IncidentText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.util.ArrayList;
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
import javax.swing.border.EmptyBorder;

/**
 * "Messages with the Dispatcher" (FR-48): the operator's chat about the assigned vessel only. With a report selected
 * in "My reports" it shows that incident's or help request's messages (a note sent with a help request is the first
 * of them) and a new message is linked to it; with "Show all messages", or when nothing is selected, it shows the
 * whole history of the vessel and a new message is a general one. Messages from other windows appear within about
 * a second: the panel reloads on {@code CHAT_MESSAGE} events, also those the change poller announces, while it is
 * on screen. The service lets an operator use only the chat of the assigned vessel (NFR-11).
 */
public class OperatorChatPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Color DISPATCHER_BACKGROUND = new Color(0xEE, 0xF4, 0xFC);

    private final transient ChatService chat;
    private final JLabel title = UiKit.heading("Messages with the Dispatcher");
    private final DefaultListModel<ChatMessage> messages = new DefaultListModel<>();
    private final JList<ChatMessage> messageList = new JList<>(messages);
    private final JLabel empty = new JLabel("No messages yet.");
    private final JCheckBox allBox = new JCheckBox("Show all messages");
    private final JTextField inputField = new JTextField();
    private final JButton sendButton = UiKit.primary("Send");
    private transient volatile Integer vesselId;
    private transient volatile CaseRow row;
    private transient List<ChatMessage> history = List.of();

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param chat the chat service
     * @param events where new messages are announced; {@code null} turns the automatic reload off (tests)
     */
    public OperatorChatPanel(ChatService chat, FleetEventPublisher events) {
        super(new BorderLayout(0, 6));
        this.chat = Objects.requireNonNull(chat, "chat");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));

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
        empty.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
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
        EventReload.attach(this, events, this::reload, FleetEventType.CHAT_MESSAGE);
        showMessages();
    }

    /**
     * Opens the chat of the operator's vessel and loads its history, or closes it.
     *
     * @param id the id of the assigned vessel, or {@code null} while the operator has none (FR-85)
     */
    public void showVessel(Integer id) {
        vesselId = id;
        history = List.of();
        showMessages();
        reload();
    }

    /**
     * Narrows the chat to one report, or widens it to the whole vessel again.
     *
     * @param selected the report selected in "My reports", or {@code null}
     */
    public void showRecord(CaseRow selected) {
        row = selected;
        title.setText(selected == null ? "Messages with the Dispatcher"
                : "Messages with the Dispatcher · " + OperatorText.reportId(selected));
        showMessages();
    }

    /** Loads the messages of the vessel in the background (FR-48). */
    public void reload() {
        Integer id = vesselId;
        if (id == null) {
            return;
        }
        UiKit.run(this, () -> chat.history(id), list -> {
            if (id.equals(vesselId)) {
                history = list;
                showMessages();
            }
        });
    }

    private boolean showingWholeHistory() {
        return row == null || allBox.isSelected();
    }

    private void showMessages() {
        CaseRow current = row;
        List<ChatMessage> shown = showingWholeHistory() ? history : ChatThread.select(history, current, false);
        messages.clear();
        shown.forEach(messages::addElement);
        if (!shown.isEmpty()) {
            messageList.ensureIndexIsVisible(shown.size() - 1);
        }
        empty.setVisible(shown.isEmpty());
        empty.setText(vesselId == null ? "There is no vessel to chat about."
                : current == null || showingWholeHistory() ? "No messages yet." : "No messages about " + OperatorText.reportId(current) + " yet.");
        boolean open = vesselId != null;
        inputField.setEnabled(open);
        sendButton.setEnabled(open);
        allBox.setEnabled(open && current != null);
    }

    /** Sends the typed message to the Dispatchers, linked to the selected report if there is one (FR-48). */
    public void onSend() {
        Integer id = vesselId;
        String text = inputField.getText();
        if (id == null || text.isBlank()) {
            return;
        }
        CaseRow current = row;
        Integer incidentId = current != null && current.kind() == CaseRow.Kind.INCIDENT ? current.id() : null;
        Integer requestId = current != null && current.kind() == CaseRow.Kind.HELP_REQUEST ? current.id() : null;
        sendButton.setEnabled(false);
        UiKit.run(this, () -> chat.send(id, text, incidentId, requestId), sent -> {
            inputField.setText("");
            reload();
        }, () -> sendButton.setEnabled(vesselId != null));
    }

    /** @return the shown messages, for tests */
    List<ChatMessage> shownMessages() {
        List<ChatMessage> list = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            list.add(messages.get(i));
        }
        return list;
    }

    /** @return the "Show all messages" check box, for tests */
    JCheckBox allBox() {
        return allBox;
    }

    /** @return the input field, for tests */
    JTextField inputField() {
        return inputField;
    }

    /** @return the send button, for tests */
    JButton sendButton() {
        return sendButton;
    }

    /** @return the title, for tests */
    String titleText() {
        return title.getText();
    }

    /** @return the text above the list when it is empty, for tests */
    String emptyText() {
        return empty.isVisible() ? empty.getText() : null;
    }

    /** One message: time and sender, with the record when the whole history is shown; then the wrapped text. */
    private final class MessageRenderer implements ListCellRenderer<ChatMessage> {

        @Override
        public Component getListCellRendererComponent(JList<? extends ChatMessage> list, ChatMessage message, int index,
                boolean selected, boolean focus) {
            JPanel cell = new JPanel(new BorderLayout(0, 2));
            boolean fromDispatcher = message.getSender() != null && message.getSender().getRole() == Role.DISPATCHER;
            cell.setBackground(fromDispatcher ? DISPATCHER_BACKGROUND : Theme.SURFACE);
            cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                    new EmptyBorder(6, 8, 6, 8)));
            JLabel heading = new JLabel(IncidentText.chatHeading(message, showingWholeHistory()));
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
