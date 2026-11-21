package com.fleetops.ui.dispatcher;

import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import java.awt.Component;
import java.util.Objects;

/**
 * Runs a Dispatcher action on an alert, incident or help request off the Swing thread (NFR-03). When someone
 * else changed the record meanwhile (FR-83), it says so in plain words and reloads the list once the
 * Dispatcher has closed the message; any other error is shown by {@link ErrorDialogs} (NFR-06, NFR-28).
 */
final class RecordAction {

    private RecordAction() {
    }

    /**
     * Runs the action.
     *
     * @param owner the component the messages belong to
     * @param what "alert", "incident" or "help request", for the stale-copy message
     * @param work the service call, run in the background
     * @param onSuccess what to do on the Swing thread after it worked
     * @param reload reloads the list, after a stale copy
     * @param always runs on the Swing thread in every case, before the rest, for example to enable buttons again
     */
    static void run(Component owner, String what, Runnable work, Runnable onSuccess, Runnable reload, Runnable always) {
        Objects.requireNonNull(work, "work");
        Background.run(() -> {
            work.run();
            return Boolean.TRUE;
        }, done -> {
            always.run();
            onSuccess.run();
        }, error -> {
            always.run();
            if (IncidentText.isStale(error)) {
                ErrorDialogs.showMessage(owner, IncidentText.staleCopy(what));
                reload.run();
            } else {
                ErrorDialogs.show(owner, error);
            }
        });
    }
}
