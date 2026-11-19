package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.fail;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

/** Test helper: waits until a condition checked on the Swing thread holds, as background loads finish later. */
public final class Ui {

    private static final long TIMEOUT_MS = 5000;

    private Ui() {
    }

    public static void waitFor(BooleanSupplier condition) throws Exception {
        long end = System.currentTimeMillis() + TIMEOUT_MS;
        AtomicBoolean ok = new AtomicBoolean();
        while (System.currentTimeMillis() < end) {
            SwingUtilities.invokeAndWait(() -> ok.set(condition.getAsBoolean()));
            if (ok.get()) {
                return;
            }
            Thread.sleep(20);
        }
        fail("The condition did not become true within " + TIMEOUT_MS + " ms");
    }
}
