package com.fleetops.ui.common;

import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.SwingWorker;

/**
 * Runs slow work off the Swing thread (NFR-03). The work runs on a background thread; the result or
 * the error is handed back on the Swing thread, where the screen may be updated.
 *
 * <p>Screens use it instead of calling a service directly, so a slow call such as a login, a route
 * calculation or a report never freezes the window.
 */
public final class Background {

    private Background() {
    }

    /**
     * Starts the work and returns at once.
     *
     * @param <T> the type of the result
     * @param work the service call; it runs on a background thread and must not touch Swing
     * @param onSuccess receives the result on the Swing thread
     * @param onError receives the error on the Swing thread (never the wrapping {@link ExecutionException})
     */
    public static <T> void run(Supplier<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Objects.requireNonNull(work, "work");
        Objects.requireNonNull(onSuccess, "onSuccess");
        Objects.requireNonNull(onError, "onError");
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return work.get();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (ExecutionException e) {
                    onError.accept(e.getCause() != null ? e.getCause() : e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    onError.accept(e);
                }
            }
        }.execute();
    }
}
