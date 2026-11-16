package com.fleetops.ui.common;

import com.fleetops.exception.FleetOpsException;
import java.awt.Component;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Shows error and information dialogs (NFR-06, NFR-28). The text always comes from
 * {@link ErrorMessages}; the details of an unexpected error go to the log file and never to the screen.
 *
 * <p>Every method may be called from any thread; the dialog is always opened on the Swing thread.
 */
public final class ErrorDialogs {

    private static final Logger LOGGER = Logger.getLogger(ErrorDialogs.class.getName());
    private static final String TITLE = "FleetOps";

    private ErrorDialogs() {
    }

    /**
     * Logs an error and tells the user about it in plain words. A {@link FleetOpsException} without a
     * cause is an expected refusal (for example a validation message) and is not logged.
     *
     * @param parent the window the dialog belongs to, or {@code null}
     * @param error what went wrong
     */
    public static void show(Component parent, Throwable error) {
        if (!(error instanceof FleetOpsException) || error.getCause() != null) {
            LOGGER.log(Level.SEVERE, "Unexpected error shown to the user", error);
        }
        showMessage(parent, ErrorMessages.messageFor(error));
    }

    /**
     * Logs a start-up failure and tells the user, then returns so the caller can exit.
     *
     * @param error what went wrong while starting
     */
    public static void showStartupFailure(Throwable error) {
        LOGGER.log(Level.SEVERE, "FleetOps could not start", error);
        showOnEdt(null, "FleetOps could not start.\n\n" + ErrorMessages.startupMessage(error),
                JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Shows an error message that is already written for the user.
     *
     * @param parent the window the dialog belongs to, or {@code null}
     * @param message the plain text to show
     */
    public static void showMessage(Component parent, String message) {
        showOnEdt(parent, message, JOptionPane.ERROR_MESSAGE);
    }

    private static void showOnEdt(Component parent, String message, int type) {
        Runnable show = () -> JOptionPane.showMessageDialog(parent, wrap(message), TITLE, type);
        if (SwingUtilities.isEventDispatchThread()) {
            show.run();
        } else {
            SwingUtilities.invokeLater(show);
        }
    }

    private static String wrap(String message) {
        return "<html><body style='width: 340px'>" + escape(message).replace("\n", "<br>") + "</body></html>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
