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
import javax.swing.ListCellRenderer;
import javax.swing.border.EmptyBorder;

/**
 * "Messages with the Dispatcher" (FR-48): the operator's chat about the assigned vessel only. With a report selected
 * in "My reports" it shows that incident's or help request's messages (a note sent with a help request is the first
 * of them) and a new message is linked to it; with "Show all messages", or when nothing is selected, it shows the
 * whole history of the vessel and a new message is a general one. A line under the input says where the next
 * message goes. The operator's own messages are on the right, the Dispatchers' on the left in light blue, as in a
 * messenger. Messages from other windows appear within about a second: the panel reloads on {@code CHAT_MESSAGE}
 * events, also those the change poller announces, while it is on screen. The service lets an operator use only the
 * chat of the assigned vessel (NFR-11).
 */
public class OperatorChatPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final Color DISPATCHER_BACKGROUND = new Color(0xE6, 0xEF, 0xFB);
    private static final Color OWN_BACKGROUND = new Color(0xEA, 0xF5, 0xEA);
    private static final int INDENT = 48;

    private final transient ChatService chat;
    /** Shows the title. */
    private final JLabel title = UiKit.heading("Messages with the Dispatcher");
    /** The chat messages shown in the list. */
    private final DefaultListModel<ChatMessage> messages = new DefaultListModel<>();
    /** The message list. */
    private final JList<ChatMessage> messageList = new JList<>(messages);
    /** Shows the empty. */
    private final JLabel empty = new JLabel("No messages yet.");
    /** The "Show all messages" check box. */
    private final JCheckBox allBox = new JCheckBox("Show all messages");
    /** The input text field. */
    private final HintTextField inputField = new HintTextField("Type a message to the Dispatcher and press Enter");
    /** The "Send" button. */
    private final JButton sendButton = UiKit.primary("Send");
    /** The target label. */
    private final JLabel targetLabel = new JLabel(" ");
    private transient volatile Integer vesselId;
    private transient volatile CaseRow row;
    private transient List<ChatMessage> history = List.of();
    private transient java.util.function.Consumer<List<ChatMessage>> onLoaded = list -> { };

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
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.add(title, BorderLayout.CENTER);
        allBox.setOpaque(false);
        top.add(allBox, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        messageList.setCellRenderer(new MessageRenderer());
        messageList.setFocusable(false);
        messageList.setBackground(Theme.SURFACE);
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
        targetLabel.setForeground(Theme.TEXT_MUTED);
        targetLabel.setFont(Theme.font(Font.PLAIN, Theme.FONT_SIZE - 1));
        JPanel south = new JPanel(new BorderLayout(0, 3));
        south.setOpaque(false);
        south.add(input, BorderLayout.CENTER);
        south.add(targetLabel, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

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

    /**
     * Tells someone the chat history after each load, for example the tab badge that counts new Dispatcher messages.
     *
     * @param listener called on the Swing thread with every message of the vessel, oldest first
     */
    public void setOnLoaded(java.util.function.Consumer<List<ChatMessage>> listener) {
        onLoaded = Objects.requireNonNull(listener, "listener");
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
                onLoaded.accept(list);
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
        targetLabel.setText(open ? OperatorText.chatTarget(current) : " ");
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
    javax.swing.JTextField inputField() {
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

    /** @return the line that says where the next message goes, for tests */
    String targetText() {
        return targetLabel.getText();
    }

    /** @return the text above the list when it is empty, for tests */
    String emptyText() {
        return empty.isVisible() ? empty.getText() : null;
    }

    /**
     * One message as a bubble: the operator's own on the right, the Dispatchers' on the left in light blue; time
     * and sender above the wrapped text, with the report when the whole history is shown.
     */
    private final class MessageRenderer implements ListCellRenderer<ChatMessage> {

        @Override
        public Component getListCellRendererComponent(JList<? extends ChatMessage> list, ChatMessage message, int index,
                boolean selected, boolean focus) {
            boolean own = message.getSender() != null && message.getSender().getRole() == Role.VESSEL_OPERATOR;
            JPanel bubble = new JPanel(new BorderLayout(0, 2));
            bubble.setBackground(own ? OWN_BACKGROUND : DISPATCHER_BACKGROUND);
            bubble.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                    new EmptyBorder(5, 8, 6, 8)));
            JLabel heading = new JLabel(OperatorText.chatHeadingForOperator(message, showingWholeHistory()));
            heading.setFont(Theme.font(Font.PLAIN, Theme.FONT_SIZE - 1));
            heading.setForeground(Theme.TEXT_MUTED);
            int width = Math.max(160, list.getWidth() - INDENT - 40);
            WrappedLabel body = new WrappedLabel(message.getBody(), width);
            body.setForeground(Theme.TEXT);
            bubble.add(heading, BorderLayout.NORTH);
            bubble.add(body, BorderLayout.CENTER);
            JPanel cell = new JPanel(new BorderLayout());
            cell.setBackground(Theme.SURFACE);
            cell.setBorder(own ? new EmptyBorder(3, INDENT, 3, 4) : new EmptyBorder(3, 4, 3, INDENT));
            cell.add(bubble, BorderLayout.CENTER);
            return cell;
        }
    }
}
