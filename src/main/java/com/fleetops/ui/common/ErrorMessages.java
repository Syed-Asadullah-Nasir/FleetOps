package com.fleetops.ui.common;

import com.fleetops.AppLogging;
import com.fleetops.exception.FleetOpsException;
import java.net.ConnectException;
import java.sql.SQLException;
import java.util.Objects;

/** Turns an exception into the plain-language text the user sees (NFR-06, NFR-28). */
public final class ErrorMessages {

    public static final String DATABASE_UNREACHABLE =
            "FleetOps cannot reach the database. Check that MySQL is running, then try again. "
                    + "Data that was already saved is not lost.";

    private static final String CONFIG_PREFIX = "Database setting";

    private ErrorMessages() {
    }

    /** Returns the message to show for an error that happened while the program was running. */
    public static String messageFor(Throwable error) {
        Objects.requireNonNull(error, "error");
        if (error instanceof FleetOpsException && hasText(error.getMessage())) {
            return error.getMessage();
        }
        if (isConnectionProblem(error)) {
            return DATABASE_UNREACHABLE;
        }
        return AppLogging.USER_MESSAGE;
    }

    /** Returns the message to show when the program could not start. */
    public static String startupMessage(Throwable error) {
        Objects.requireNonNull(error, "error");
        if (error instanceof IllegalStateException && error.getMessage() != null
                && error.getMessage().startsWith(CONFIG_PREFIX)) {
            return error.getMessage();
        }
        return messageFor(error);
    }

    static boolean isConnectionProblem(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof ConnectException) {
                return true;
            }
            if (cause instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().startsWith("08")) {
                return true;
            }
            String name = cause.getClass().getSimpleName();
            if (name.equals("JDBCConnectionException") || name.equals("CommunicationsException")
                    || name.equals("CJCommunicationsException")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}
