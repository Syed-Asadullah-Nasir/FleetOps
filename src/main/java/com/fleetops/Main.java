package com.fleetops;

/**
 * Entry point of the FleetOps application.
 *
 * <p>For now it only prints a startup message. The login window is opened from here
 * once the user interface exists.
 */
public final class Main {

    private Main() {
    }

    /**
     * Starts FleetOps.
     *
     * @param args command-line arguments (not used)
     */
    public static void main(String[] args) {
        System.out.println("FleetOps is starting (Java " + Runtime.version() + ").");
    }
}
