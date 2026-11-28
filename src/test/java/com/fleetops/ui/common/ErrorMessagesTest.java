package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.AppLogging;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import java.net.ConnectException;
import java.sql.SQLException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ErrorMessagesTest {

    @Test
    void fleetOpsExceptionShowsItsOwnMessage() {
        assertEquals("Invalid username or password.",
                ErrorMessages.messageFor(new AuthenticationException("Invalid username or password.")));
        assertEquals("A user name is required.",
                ErrorMessages.messageFor(new ValidationException("username", "A user name is required.")));
    }

    @Test
    void unexpectedErrorShowsOnlyThePlainMessage() {
        String message = ErrorMessages.messageFor(new NullPointerException("secret.Internal.Class was null"));

        assertEquals(AppLogging.USER_MESSAGE, message);
        assertFalse(message.contains("Exception"));
        assertFalse(message.contains("secret"));
    }

    @Test
    void lostConnectionGetsTheDatabaseMessage() {
        RuntimeException wrapped = new RuntimeException("could not open session",
                new SQLException("Communications link failure", "08S01"));

        assertEquals(ErrorMessages.DATABASE_UNREACHABLE, ErrorMessages.messageFor(wrapped));
        assertEquals(ErrorMessages.DATABASE_UNREACHABLE,
                ErrorMessages.messageFor(new IllegalStateException(new ConnectException("refused"))));
    }

    @Test
    void otherSqlErrorsAreNotReportedAsLostConnection() {
        assertFalse(ErrorMessages.isConnectionProblem(new RuntimeException(new SQLException("bad column", "42S22"))));
    }

    @Test
    void connectionErrorsAreRecognisedByTheirClassName() {
        assertTrue(ErrorMessages.isConnectionProblem(new JDBCConnectionException()));
    }

    @Test
    void startupExplainsAMissingConfigurationFile() {
        IllegalStateException missing = new IllegalStateException("Database settings not found: config.properties");

        assertEquals("Database settings not found: config.properties", ErrorMessages.startupMessage(missing));
        assertEquals(AppLogging.USER_MESSAGE, ErrorMessages.startupMessage(new IllegalStateException("other")));
    }

    @Test
    void blankFleetOpsMessageFallsBackToThePlainMessage() {
        assertEquals(AppLogging.USER_MESSAGE, ErrorMessages.messageFor(new AuthenticationException(" ")));
    }

    /** Has the simple class name of Hibernate's connection exception, without depending on Hibernate. */
    private static final class JDBCConnectionException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
