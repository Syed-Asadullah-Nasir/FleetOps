package com.fleetops.ui.operator;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.ui.dispatcher.CaseRow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Counts what is new for the Operator since the last look, for the badges on the two tab titles (FR-43, FR-48,
 * FR-51). Pure: it is told what was loaded and when the operator looked, and counts.
 *
 * <ul>
 *   <li><b>Reports:</b> a report whose status or Dispatcher response is different from the last time the operator
 *       saw "My vessel". A report the operator has just sent is not new to them, so a report seen for the first time
 *       only becomes the baseline.</li>
 *   <li><b>Messages:</b> messages from a Dispatcher after the last message the operator saw in the chat. The
 *       operator's own messages are never new.</li>
 * </ul>
 * The first load of each is only the baseline, so nothing counts at login.
 */
public final class UnreadTracker {

    private final Map<String, String> seenReports = new HashMap<>();
    private Map<String, String> latestReports = Map.of();
    private boolean reportsKnown;
    private int lastSeenMessageId = -1;
    private int unreadMessages;

    /** Creates a tracker that has seen nothing yet; the first loads only set the baseline. */
    public UnreadTracker() {
        // the fields above start with no baseline
    }
    private int latestMessageId = -1;
    private List<ChatMessage> latestMessages = List.of();

    /**
     * Takes the reports as just loaded.
     *
     * @param rows the operator's incidents and help requests
     */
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

    /**
     * Returns how many reports changed since the operator last looked.
     *
     * @return how many reports changed since the operator last looked
     */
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

    /**
     * Takes the chat history as just loaded.
     *
     * @param history every message of the vessel, oldest first
     */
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

    /**
     * Returns how many Dispatcher messages arrived since the operator last saw the chat.
     *
     * @return how many Dispatcher messages arrived since the operator last saw the chat
     */
    public int unreadMessages() {
        return unreadMessages;
    }

    /**
     * Puts a count into a tab title.
     *
     * @param base the title, for example "My vessel"
     * @param count what is new
     * @return for example "My vessel (2)", or the title alone when nothing is new
     */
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
