package com.fleetops.ui.admin;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.ui.map.MapFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class AuditText {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);

    private AuditText() {
    }

    static String time(AuditLog entry) {
        return entry.getLoggedAt() == null ? "-" : TIME.format(entry.getLoggedAt());
    }

    static String record(AuditLog entry) {
        return MapFormat.words(entry.getEntityType()) + " #" + entry.getEntityId();
    }

    static String action(AuditLog entry) {
        String text = entry.getAction() == null ? "" : entry.getAction().replace('_', ' ').toLowerCase(Locale.ROOT);
        return text.isEmpty() ? "-" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static String value(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    static String user(AuditLog entry) {
        String username = entry.getUser().getUsername();
        String name = entry.getUser().getFullName();
        return name == null || name.isBlank() ? username : name + " (" + username + ")";
    }

    static String kind(AuditEntityType type) {
        return type == null ? "All records" : MapFormat.words(type);
    }
}
