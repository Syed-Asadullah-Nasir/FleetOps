package com.fleetops;

import com.fleetops.domain.model.User;
import com.fleetops.ui.admin.AdminPanel;
import com.fleetops.ui.admin.AdminServices;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.dispatcher.DispatcherDashboard;
import com.fleetops.ui.dispatcher.DispatcherServices;
import com.fleetops.ui.frame.FirstAdministratorDialog;
import com.fleetops.ui.frame.LoginFrame;
import com.fleetops.ui.frame.MainFrame;
import com.fleetops.ui.frame.RoleViews;
import com.fleetops.ui.frame.StartupWindow;
import com.fleetops.ui.operator.OperatorConsole;
import com.fleetops.ui.operator.OperatorServices;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Logger;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Entry point of FleetOps.
 *
 * <p>It sets up file logging, builds the application ({@link AppContext}) in the background, asks for the
 * first Administrator if the system has no account yet, and opens the login window. Closing a window
 * ends the program and shuts the heartbeat and the simulated clock down first. The window code stays in
 * {@code com.fleetops.ui}; this class only connects the steps.
 */
public final class Main {

    private static final Path LOG_DIRECTORY = Path.of("logs");
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    private static AppContext context;
    private static StartupWindow startup;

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
        AppLogging.installUncaughtExceptionHandler(message -> ErrorDialogs.showMessage(null, message));
        LOGGER.info("FleetOps started on Java " + Runtime.version());
        SwingUtilities.invokeLater(Main::start);
    }

    /**
     * Shows the start-up window, then builds the application off the Swing thread and continues with the
     * first-start check. The window must stay open until the next one is shown, or Java ends the program.
     */
    private static void start() {
        Theme.install();
        startup = new StartupWindow();
        startup.setVisible(true);
        Background.run(AppContext::create, Main::checkFirstStart, Main::failStart);
    }

    private static void checkFirstStart(AppContext created) {
        context = created;
        Runtime.getRuntime().addShutdownHook(new Thread(created::close, "fleetops-shutdown"));
        Background.run(() -> created.bootstrap().isNeeded(), needed -> {
            if (needed) {
                closeStartupWindow();
                if (!FirstAdministratorDialog.showDialog(created.bootstrap())) {
                    exit();
                    return;
                }
            }
            created.start();
            showLogin();
            closeStartupWindow();
        }, Main::failStart);
    }

    private static void closeStartupWindow() {
        if (startup != null) {
            startup.dispose();
            startup = null;
        }
    }

    private static void failStart(Throwable error) {
        closeStartupWindow();
        ErrorDialogs.showStartupFailure(error);
        if (context != null) {
            context.close();
        }
        AppLogging.shutdown();
        System.exit(1);
    }

    private static void showLogin() {
        LoginFrame login = new LoginFrame(context.auth(), user -> showMain(user));
        endProgramWhenClosed(login);
        login.setVisible(true);
    }

    private static void showMain(User user) {
        AppLogging.setCurrentUser(user.getUsername());
        LOGGER.info("Logged in as " + user.getRole());
        context.startChangePolling();
        MainFrame[] holder = new MainFrame[1];
        holder[0] = new MainFrame(user, roleViews(context), () -> logout(holder[0]), context.status());
        endProgramWhenClosed(holder[0]);
        holder[0].setVisible(true);
        closeOtherFrames(holder[0]);
    }

    /**
     * The screens of the roles: the Administrator screen for Administrators, the Dispatcher screen for
     * Dispatchers, the Vessel Operator console for Vessel Operators (row 20). The screens get services, never
     * the context itself.
     */
    static RoleViews roleViews(AppContext app) {
        return (role, user) -> switch (role) {
            case ADMINISTRATOR -> new AdminPanel(adminServices(app));
            case DISPATCHER -> new DispatcherDashboard(dispatcherServices(app));
            case VESSEL_OPERATOR -> new OperatorConsole(operatorServices(app), user);
        };
    }

    /** Hands the Vessel Operator screen the services it uses. */
    static OperatorServices operatorServices(AppContext app) {
        return new OperatorServices(app.vessels(), app.voyages(), app.fuel(), app.incidents(), app.chat(), app.map(),
                app.events());
    }

    /** Hands the Administrator screen the services it uses. */
    static AdminServices adminServices(AppContext app) {
        return new AdminServices(app.users(), app.vessels(), app.ports(), app.imports(), app.areas(), app.alerts(),
                app.fuel(), app.settings(), app.reports(), app.voyages(), app.map(), app.events(), app.audit());
    }

    /** Hands the Dispatcher screen the services it uses. */
    static DispatcherServices dispatcherServices(AppContext app) {
        return new DispatcherServices(app.voyages(), app.vessels(), app.ports(), app.alerts(), app.incidents(),
                app.chat(), app.simulation(), app.map(), app.reports(), app.events());
    }

    private static void logout(MainFrame main) {
        Background.run(() -> {
            context.logout();
            return Boolean.TRUE;
        }, done -> backToLogin(main), error -> {
            ErrorDialogs.logIfUnexpected(error);
            backToLogin(main);
        });
    }

    private static void backToLogin(MainFrame main) {
        AppLogging.setCurrentUser(null);
        showLogin();
        main.dispose();
    }

    /** Closes the login window that is still open behind the new main window. */
    private static void closeOtherFrames(JFrame keep) {
        for (java.awt.Frame frame : java.awt.Frame.getFrames()) {
            if (frame != keep && frame instanceof LoginFrame) {
                frame.dispose();
            }
        }
    }

    private static void endProgramWhenClosed(JFrame frame) {
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }
        });
    }

    /** Stops the clock and the heartbeat off the Swing thread, then ends the program. */
    private static void exit() {
        Background.run(() -> {
            if (context != null) {
                context.close();
            }
            return Boolean.TRUE;
        }, done -> terminate(), error -> terminate());
    }

    private static void terminate() {
        LOGGER.info("FleetOps is closing");
        AppLogging.shutdown();
        System.exit(0);
    }
}
