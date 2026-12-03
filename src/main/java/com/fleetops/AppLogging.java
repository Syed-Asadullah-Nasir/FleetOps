package com.fleetops;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Application logging (NFR-28). */
public final class AppLogging {

    public static final String LOG_FILE_NAME = "fleetops.log";
    public static final String NO_USER = "-";

    public static final String USER_MESSAGE =
            "An unexpected error occurred. The details were saved in the log file.";

    private static final Logger LOGGER = Logger.getLogger(AppLogging.class.getName());
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    private static volatile String currentUser = NO_USER;
    private static FileHandler fileHandler;

    private AppLogging() {
    }

    /** Sends log output to a file in the given directory, creating the directory if needed. */
    public static synchronized void configure(Path logDirectory) throws IOException {
        Objects.requireNonNull(logDirectory, "logDirectory");
        Files.createDirectories(logDirectory);
        shutdown();

        String pattern = logDirectory.resolve(LOG_FILE_NAME).toString().replace('\\', '/');
        FileHandler handler = new FileHandler(pattern, true);
        handler.setEncoding(StandardCharsets.UTF_8.name());
        handler.setFormatter(new LogFormatter());
        handler.setLevel(Level.INFO);

        Logger root = Logger.getLogger("");
        for (Handler existing : root.getHandlers()) {
            root.removeHandler(existing);
        }
        root.addHandler(handler);
        root.setLevel(Level.INFO);
        fileHandler = handler;
    }

    /** Stops writing to the log file and closes it. */
    public static synchronized void shutdown() {
        if (fileHandler != null) {
            Logger.getLogger("").removeHandler(fileHandler);
            fileHandler.close();
            fileHandler = null;
        }
    }

    /** Sets the user name that is written on every following log line. */
    public static void setCurrentUser(String username) {
        currentUser = (username == null || username.isBlank()) ? NO_USER : username;
    }

    /** Returns the user name that is currently written on log lines. */
    public static String getCurrentUser() {
        return currentUser;
    }

    /** Logs every uncaught exception on any thread, with its stack trace. */
    public static void installUncaughtExceptionHandler(Consumer<String> userMessageSink) {
        Objects.requireNonNull(userMessageSink, "userMessageSink");
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> handleUncaught(thread, error, userMessageSink));
    }

    static void handleUncaught(Thread thread, Throwable error, Consumer<String> userMessageSink) {
        LOGGER.log(Level.SEVERE, "Uncaught exception in thread " + thread.getName(), error);
        userMessageSink.accept(USER_MESSAGE);
    }

    static final class LogFormatter extends Formatter {
        @Override
        public String format(LogRecord record) {
            StringBuilder line = new StringBuilder()
                    .append(TIMESTAMP.format(record.getInstant()))
                    .append(' ').append(record.getLevel().getName())
                    .append(" [").append(currentUser).append("] ")
                    .append(record.getLoggerName())
                    .append(" - ").append(formatMessage(record))
                    .append(System.lineSeparator());
            if (record.getThrown() != null) {
                StringWriter trace = new StringWriter();
                record.getThrown().printStackTrace(new PrintWriter(trace));
                line.append(trace);
            }
            return line.toString();
        }
    }
}
