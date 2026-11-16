package com.fleetops.ui.common;

import com.fleetops.AppLogging;
import com.fleetops.exception.FleetOpsException;
import java.net.ConnectException;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Turns an exception into the plain-language text the user sees (NFR-06, NFR-28). It has no Swing
 * code, so it can be tested without a window.
 *
 * <p>A {@link FleetOpsException} already carries a message written for the user. A lost database
 * connection gets its own message (NFR-08). Everything else gets {@link AppLogging#USER_MESSAGE};
 * the technical details never reach the screen.
 */
public final class ErrorMessages {

    /** Shown when the database cannot be reached (NFR-08). */
    public static final String DATABASE_UNREACHABLE =
            "FleetOps cannot reach the database. Check that MySQL is running, then try again. "
                    + "Data that was already saved is not lost.";

    private static final String CONFIG_PREFIX = "Database setting";

    private ErrorMessages() {
    }

    /**
     * Returns the message to show for an error that happened while the program was running.
     *
     * @param error what went wrong
     * @return a plain message without a stack trace or class names
     */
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

    /**
     * Returns the message to show when the program could not start. A missing or incomplete
     * {@code config.properties} is explained, because the Administrator can fix it.
     *
     * @param error what went wrong while starting
     * @return a plain message without a stack trace or class names
     */
    public static String startupMessage(Throwable error) {
        Objects.requireNonNull(error, "error");
        if (error instanceof IllegalStateException && error.getMessage() != null
                && error.getMessage().startsWith(CONFIG_PREFIX)) {
            return error.getMessage();
        }
        return messageFor(error);
    }

    /**
     * Tells whether an error is, or was caused by, a lost or refused database connection.
     *
     * @param error the error to look at
     * @return {@code true} if the database could not be reached
     */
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
