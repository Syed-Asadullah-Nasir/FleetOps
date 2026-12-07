package com.fleetops.ui.common;

import com.fleetops.exception.FleetOpsException;
import java.awt.Component;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** Shows error and information dialogs (NFR-06, NFR-28). */
public final class ErrorDialogs {

    private static final Logger LOGGER = Logger.getLogger(ErrorDialogs.class.getName());
    private static final String TITLE = "FleetOps";
    private static final int DIALOG_TEXT_WIDTH = 380;

    private ErrorDialogs() {
    }

    /** Logs an error and tells the user about it in plain words. */
    public static void show(Component parent, Throwable error) {
        logIfUnexpected(error);
        showMessage(parent, ErrorMessages.messageFor(error));
    }

    /** Logs an error unless it is an expected refusal. */
    public static void logIfUnexpected(Throwable error) {
        if (!(error instanceof FleetOpsException) || error.getCause() != null) {
            LOGGER.log(Level.SEVERE, "Unexpected error shown to the user", error);
        }
    }

    /** Logs a start-up failure and tells the user, then returns so the caller can exit. */
    public static void showStartupFailure(Throwable error) {
        LOGGER.log(Level.SEVERE, "FleetOps could not start", error);
        showOnEdt(null, "FleetOps could not start.\n\n" + ErrorMessages.startupMessage(error),
                JOptionPane.ERROR_MESSAGE);
    }

    /** Shows an error message that is already written for the user. */
    public static void showMessage(Component parent, String message) {
        showOnEdt(parent, message, JOptionPane.ERROR_MESSAGE);
    }

    private static void showOnEdt(Component parent, String message, int type) {
        Runnable show = () -> JOptionPane.showMessageDialog(parent, new WrappedLabel(message, DIALOG_TEXT_WIDTH), TITLE, type);
        if (SwingUtilities.isEventDispatchThread()) {
            show.run();
        } else {
            SwingUtilities.invokeLater(show);
        }
    }
}
