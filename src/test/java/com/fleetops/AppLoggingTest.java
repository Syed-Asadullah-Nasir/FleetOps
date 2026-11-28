package com.fleetops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class AppLoggingTest {

    private static final String TIMESTAMP_AND_LEVEL =
            "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} %s \\[%s\\] %s - %s";

    @TempDir
    Path logDir;

    private final Logger logger = Logger.getLogger("com.fleetops.test");
    private Thread.UncaughtExceptionHandler previousHandler;

    @BeforeEach
    void rememberHandler() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        AppLogging.setCurrentUser(null);
    }

    @AfterEach
    void cleanUp() {
        AppLogging.shutdown();
        AppLogging.setCurrentUser(null);
        Thread.setDefaultUncaughtExceptionHandler(previousHandler);
    }

    private String readLog() throws IOException {
        return Files.readString(logDir.resolve(AppLogging.LOG_FILE_NAME), StandardCharsets.UTF_8);
    }

    @Test
    void configureCreatesMissingDirectoryAndLogFile() throws IOException {
        Path nested = logDir.resolve("a").resolve("logs");

        AppLogging.configure(nested);
        logger.info("hello");

        assertTrue(Files.isRegularFile(nested.resolve(AppLogging.LOG_FILE_NAME)));
    }

    @Test
    void logLineHasTimestampLevelUserLoggerAndMessage() throws IOException {
        AppLogging.configure(logDir);

        logger.warning("something odd");

        String expected = String.format(TIMESTAMP_AND_LEVEL, "WARNING", "-", "com\\.fleetops\\.test", "something odd");
        assertTrue(readLog().lines().anyMatch(line -> line.matches(expected)), readLog());
    }

    @Test
    void logLineCarriesTheSignedInUser() throws IOException {
        AppLogging.configure(logDir);

        AppLogging.setCurrentUser("dispatcher1");
        logger.info("planned a voyage");
        AppLogging.setCurrentUser(null);
        logger.info("signed out");

        String log = readLog();
        assertTrue(log.contains("[dispatcher1] com.fleetops.test - planned a voyage"), log);
        assertTrue(log.contains("[-] com.fleetops.test - signed out"), log);
    }

    @Test
    void blankUserNameFallsBackToNoUser() {
        AppLogging.setCurrentUser("   ");

        assertEquals(AppLogging.NO_USER, AppLogging.getCurrentUser());
    }

    @Test
    void exceptionStackTraceIsWrittenToTheFile() throws IOException {
        AppLogging.configure(logDir);

        logger.log(java.util.logging.Level.SEVERE, "save failed", new IllegalStateException("boom"));

        String log = readLog();
        assertTrue(log.contains("SEVERE"), log);
        assertTrue(log.contains("java.lang.IllegalStateException: boom"), log);
        assertTrue(log.contains("at com.fleetops.AppLoggingTest"), log);
    }

    @Test
    void configureAgainDoesNotDuplicateLines() throws IOException {
        AppLogging.configure(logDir);
        AppLogging.configure(logDir);

        logger.info("only once");

        long count = readLog().lines().filter(line -> line.contains("only once")).count();
        assertEquals(1, count);
    }

    @Test
    void onlyTheFileHandlerIsLeftOnTheRootLogger() throws IOException {
        AppLogging.configure(logDir);

        Handler[] handlers = Logger.getLogger("").getHandlers();

        assertEquals(1, handlers.length);
        assertTrue(handlers[0] instanceof FileHandler);
    }

    @Test
    void shutdownStopsWritingToTheFile() throws IOException {
        AppLogging.configure(logDir);
        logger.info("before");

        AppLogging.shutdown();
        logger.info("after");

        String log = readLog();
        assertTrue(log.contains("before"));
        assertFalse(log.contains("after"));
    }

    @Test
    void uncaughtErrorIsLoggedAndUserOnlyGetsAPlainMessage() throws IOException {
        AppLogging.configure(logDir);
        List<String> shown = new ArrayList<>();

        AppLogging.handleUncaught(Thread.currentThread(), new IllegalArgumentException("secret detail"), shown::add);

        assertEquals(List.of(AppLogging.USER_MESSAGE), shown);
        assertFalse(shown.get(0).contains("IllegalArgumentException"));
        assertFalse(shown.get(0).contains("secret detail"));
        String log = readLog();
        assertTrue(log.contains("Uncaught exception in thread " + Thread.currentThread().getName()), log);
        assertTrue(log.contains("java.lang.IllegalArgumentException: secret detail"), log);
    }

    @Test
    void installedHandlerCatchesExceptionsFromOtherThreads() throws Exception {
        AppLogging.configure(logDir);
        List<String> shown = new ArrayList<>();
        AppLogging.installUncaughtExceptionHandler(shown::add);

        Thread worker = new Thread(() -> {
            throw new UnsupportedOperationException("worker failed");
        }, "test-worker");
        worker.start();
        worker.join();

        assertNotNull(Thread.getDefaultUncaughtExceptionHandler());
        assertEquals(List.of(AppLogging.USER_MESSAGE), shown);
        String log = readLog();
        assertTrue(log.contains("Uncaught exception in thread test-worker"), log);
        assertTrue(log.contains("java.lang.UnsupportedOperationException: worker failed"), log);
    }
}
