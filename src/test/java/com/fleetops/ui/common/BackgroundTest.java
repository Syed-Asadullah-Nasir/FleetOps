package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.exception.ValidationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class BackgroundTest {

    private static final long WAIT_SECONDS = 10;

    @Test
    void workRunsOffTheSwingThreadAndResultComesBackOnIt() throws Exception {
        AtomicReference<Thread> workThread = new AtomicReference<>();
        AtomicReference<Thread> resultThread = new AtomicReference<>();
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);

        Background.run(() -> {
            workThread.set(Thread.currentThread());
            return "answer";
        }, value -> {
            resultThread.set(Thread.currentThread());
            result.set(value);
            done.countDown();
        }, error -> done.countDown());

        assertTrue(done.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals("answer", result.get());
        assertFalse(isSwingThread(workThread.get()));
        assertTrue(isSwingThread(resultThread.get()));
        assertNotSame(workThread.get(), resultThread.get());
    }

    @Test
    void errorComesBackUnwrappedOnTheSwingThread() throws Exception {
        ValidationException failure = new ValidationException("username", "Please enter your user name.");
        AtomicReference<Throwable> error = new AtomicReference<>();
        AtomicReference<Thread> errorThread = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);

        Background.run(() -> {
            throw failure;
        }, value -> done.countDown(), e -> {
            error.set(e);
            errorThread.set(Thread.currentThread());
            done.countDown();
        });

        assertTrue(done.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertSame(failure, error.get());
        assertInstanceOf(ValidationException.class, error.get());
        assertTrue(isSwingThread(errorThread.get()));
    }

    private static boolean isSwingThread(Thread thread) throws Exception {
        AtomicReference<Thread> edt = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> edt.set(Thread.currentThread()));
        return edt.get() == thread;
    }
}
