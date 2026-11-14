package com.fleetops;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * Entry point of the FleetOps application.
 *
 * <p>It sets up file logging and then prints a startup message. The login window is
 * opened from here once the user interface exists.
 */
public final class Main {

    private static final Path LOG_DIRECTORY = Path.of("logs");

    private Main() {
    }

    /**
     * Starts FleetOps.
     *
     * @param args command-line arguments (not used)
     */
    public static void main(String[] args) {
        try {
            AppLogging.configure(LOG_DIRECTORY);
        } catch (IOException e) {
            System.err.println("FleetOps could not create its log file in '" + LOG_DIRECTORY + "'.");
            System.exit(1);
        }
        AppLogging.installUncaughtExceptionHandler(System.err::println);

        Logger.getLogger(Main.class.getName()).info("FleetOps started on Java " + Runtime.version());
        System.out.println("FleetOps is starting (Java " + Runtime.version() + ").");
    }
}
