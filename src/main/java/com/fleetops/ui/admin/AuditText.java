package com.fleetops.ui.admin;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.ui.map.MapFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Texts of the Audit Log tab, without Swing, so they can be unit-tested: how an entry's time, record, action and
 * values are written in the table.
 */
final class AuditText {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);

    private AuditText() {
    }

    /**
     * Writes the time of an entry.
     *
     * @param entry the entry
     * @return for example {@code 2026-11-20 10:05:00}, or "-" if the entry has no time
     */
    static String time(AuditLog entry) {
        return entry.getLoggedAt() == null ? "-" : TIME.format(entry.getLoggedAt());
    }

    /**
     * Names the record an entry is about.
     *
     * @param entry the entry
     * @return for example {@code Voyage #7}
     */
    static String record(AuditLog entry) {
        return MapFormat.words(entry.getEntityType()) + " #" + entry.getEntityId();
    }

    /**
     * Writes an action in words.
     *
     * @param entry the entry
     * @return for example {@code Role change} for {@code ROLE_CHANGE}
     */
    static String action(AuditLog entry) {
        String text = entry.getAction() == null ? "" : entry.getAction().replace('_', ' ').toLowerCase(Locale.ROOT);
        return text.isEmpty() ? "-" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /**
     * Writes an old or new value.
     *
     * @param value the value, or {@code null}
     * @return the value, or "-" if there is none
     */
    static String value(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    /**
     * Writes the name of the user who made the change.
     *
     * @param entry the entry
     * @return the user's name and username, for example {@code Dina (dina)}
     */
    static String user(AuditLog entry) {
        String username = entry.getUser().getUsername();
        String name = entry.getUser().getFullName();
        return name == null || name.isBlank() ? username : name + " (" + username + ")";
    }

    /**
     * Writes the choice "every kind of record" or one kind, for the filter.
     *
     * @param type the kind, or {@code null} for all
     * @return the words
     */
    static String kind(AuditEntityType type) {
        return type == null ? "All records" : MapFormat.words(type);
    }
}
