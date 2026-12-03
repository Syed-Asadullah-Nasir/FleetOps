package com.fleetops.ui.operator;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.ui.dispatcher.CaseRow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Counts what is new for the operator, for the tab badges. */
public final class UnreadTracker {

    private final Map<String, String> seenReports = new HashMap<>();
    private Map<String, String> latestReports = Map.of();
    private boolean reportsKnown;
    private int lastSeenMessageId = -1;
    private int unreadMessages;

    /** Creates a tracker that has seen nothing yet; the first loads only set the baseline. */
    public UnreadTracker() {}
    private int latestMessageId = -1;
    private List<ChatMessage> latestMessages = List.of();

    /** Takes the reports as just loaded. */
    public void reportsLoaded(List<CaseRow> rows) {
        Objects.requireNonNull(rows, "rows");
        Map<String, String> latest = new HashMap<>();
        for (CaseRow row : rows) {
            latest.put(OperatorText.reportId(row), signature(row));
        }
        latestReports = latest;
        if (!reportsKnown) {
            reportsKnown = true;
            seenReports.putAll(latest);
            return;
        }
        latest.forEach(seenReports::putIfAbsent);
    }

    /** The operator looked at "My vessel": every report counts as seen. */
    public void reportsSeen() {
        seenReports.clear();
        seenReports.putAll(latestReports);
    }

    /** Returns how many reports changed since the operator last looked. */
    public int unreadReports() {
        int count = 0;
        for (Map.Entry<String, String> entry : latestReports.entrySet()) {
            String seen = seenReports.get(entry.getKey());
            if (seen != null && !seen.equals(entry.getValue())) {
                count++;
            }
        }
        return count;
    }

    /** Takes the chat history as just loaded. */
    public void messagesLoaded(List<ChatMessage> history) {
        Objects.requireNonNull(history, "history");
        latestMessages = List.copyOf(history);
        latestMessageId = history.stream().mapToInt(ChatMessage::getMessageId).max().orElse(0);
        if (lastSeenMessageId < 0) {
            lastSeenMessageId = latestMessageId;
        }
        unreadMessages = (int) latestMessages.stream()
                .filter(m -> m.getMessageId() > lastSeenMessageId && fromDispatcher(m))
                .count();
    }

    /** The operator saw the chat: every message counts as read. */
    public void messagesSeen() {
        if (latestMessageId >= 0) {
            lastSeenMessageId = latestMessageId;
        }
        unreadMessages = 0;
    }

    /** Returns how many Dispatcher messages arrived since the operator last saw the chat. */
    public int unreadMessages() {
        return unreadMessages;
    }

    /** Puts a count into a tab title. */
    public static String title(String base, int count) {
        return count > 0 ? base + " (" + count + ")" : base;
    }

    private static String signature(CaseRow row) {
        return row.status() + "|" + (row.response() == null ? "" : row.response());
    }

    private static boolean fromDispatcher(ChatMessage message) {
        return message.getSender() != null && message.getSender().getRole() == Role.DISPATCHER;
    }
}
