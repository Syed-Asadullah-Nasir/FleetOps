package com.fleetops;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.ReportRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.UserRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateAssistanceRequestRepository;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernateChatRepository;
import com.fleetops.repository.hibernate.HibernateIncidentRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateUtil;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.DatabaseManager;
import com.fleetops.repository.jdbc.JdbcAuditLogRepository;
import com.fleetops.repository.jdbc.JdbcChangeStampRepository;
import com.fleetops.repository.jdbc.JdbcPresenceRepository;
import com.fleetops.repository.jdbc.JdbcReportRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.repository.jdbc.JdbcUnitOfWork;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.admin.StatusService;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.auth.AdminBootstrap;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.auth.PresenceService;
import com.fleetops.service.auth.UserService;
import com.fleetops.service.fleet.ImportService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.sync.ChangePoller;
import com.fleetops.service.voyage.ConflictDetectionService;
import com.fleetops.service.voyage.DiversionAdvisor;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.RoutingService;
import com.fleetops.service.voyage.SimulationService;
import com.fleetops.service.voyage.VoyageService;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.hibernate.SessionFactory;

/** Composition root: builds and connects every repository and service (FR-87). */
public final class AppContext implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(AppContext.class.getName());

    private final SessionFactory sessionFactory;
    private final boolean ownsSessionFactory;
    private final AtomicBoolean closed = new AtomicBoolean();

    private final FleetEventPublisher events;
    private final AuthService auth;
    private final AdminBootstrap bootstrap;
    private final UserService users;
    private final VesselService vessels;
    private final PortService ports;
    private final RestrictedAreaService areas;
    private final ImportService imports;
    private final MapService map;
    private final RoutingService routing;
    private final FuelService fuel;
    private final VoyageService voyages;
    private final ConflictDetectionService conflicts;
    private final SimulationService simulation;
    private final AlertService alerts;
    private final IncidentService incidents;
    private final ChatService chat;
    private final ChangePoller poller;
    private final ReportService reports;
    private final SettingsService settings;
    private final AuditService audit;
    private final PresenceService presence;
    private final StatusService status;

    /** Connects to the MySQL database in config.properties and builds everything. */
    public static AppContext create() {
        DatabaseManager db = DatabaseManager.fromConfig();
        return new AppContext(db, HibernateUtil.build(db.getDataSource()), true, Clock.systemDefaultZone(),
                new FleetEventPublisher());
    }

    /** Builds everything on an existing database, for tests. */
    public AppContext(DatabaseManager db, SessionFactory sessionFactory, Clock clock) {
        this(db, sessionFactory, clock, new FleetEventPublisher());
    }

    /** Builds everything on an existing database with a given event publisher. */
    public AppContext(DatabaseManager db, SessionFactory sessionFactory, Clock clock, FleetEventPublisher events) {
        this(db, sessionFactory, false, clock, events);
    }

    private AppContext(DatabaseManager db, SessionFactory sessionFactory, boolean ownsSessionFactory, Clock clock,
            FleetEventPublisher events) {
        Objects.requireNonNull(db, "db");
        Objects.requireNonNull(clock, "clock");
        this.events = Objects.requireNonNull(events, "events");
        this.sessionFactory = Objects.requireNonNull(sessionFactory, "sessionFactory");
        this.ownsSessionFactory = ownsSessionFactory;

        PasswordHasher hasher = new PasswordHasher();
        UserRepository userRepository = new HibernateUserRepository(sessionFactory);
        VesselRepository vesselRepository = new HibernateVesselRepository(sessionFactory);
        PortRepository portRepository = new HibernatePortRepository(sessionFactory);
        RestrictedAreaRepository areaRepository = new HibernateRestrictedAreaRepository(sessionFactory);
        VoyageRepository voyageRepository = new HibernateVoyageRepository(sessionFactory);
        AlertRepository alertRepository = new HibernateAlertRepository(sessionFactory);
        IncidentRepository incidentRepository = new HibernateIncidentRepository(sessionFactory);
        AssistanceRequestRepository requestRepository = new HibernateAssistanceRequestRepository(sessionFactory);
        SettingsRepository settingsRepository = new JdbcSettingsRepository(db);
        ReportRepository reportRepository = new JdbcReportRepository(db);
        UnitOfWork hibernateWork = new HibernateUnitOfWork(sessionFactory);
        UnitOfWork jdbcWork = new JdbcUnitOfWork(db);

        this.auth = new AuthService(userRepository, hasher, clock);
        this.presence = new PresenceService(new JdbcPresenceRepository(db), auth, clock);
        this.audit = new AuditService(new HibernateAuditLogRepository(sessionFactory), auth);
        AuditService jdbcAudit = new AuditService(new JdbcAuditLogRepository(db), auth);

        this.bootstrap = new AdminBootstrap(userRepository, hasher, audit, hibernateWork);
        this.users = new UserService(userRepository, hasher, auth, audit, hibernateWork);

        PositionCheck positions = new PositionCheck(settingsRepository);
        this.vessels = new VesselService(vesselRepository, voyageRepository, userRepository, portRepository,
                positions, auth);
        this.ports = new PortService(portRepository, auth, positions, voyageRepository, audit, hibernateWork, events);
        this.areas = new RestrictedAreaService(areaRepository, vesselRepository, auth, events, audit, hibernateWork);
        this.imports = new ImportService(hibernateWork, vesselRepository, portRepository, positions, auth);
        this.map = new MapService(vesselRepository, portRepository, areaRepository, voyageRepository, alertRepository,
                requestRepository, auth, positions);

        this.fuel = new FuelService(settingsRepository, auth);
        this.routing = new RoutingService(areaRepository, portRepository, positions, auth);
        this.alerts = new AlertService(alertRepository, settingsRepository, requestRepository, audit, hibernateWork,
                events, auth);
        DiversionAdvisor advisor = new DiversionAdvisor(routing, portRepository, fuel);
        this.voyages = new VoyageService(voyageRepository, vesselRepository, portRepository, routing, fuel, audit,
                positions, hibernateWork, events, auth, clock, advisor);
        this.conflicts = new ConflictDetectionService(alerts, areaRepository, voyageRepository, vesselRepository,
                routing, advisor);
        this.simulation = new SimulationService(voyageRepository, vesselRepository, voyages, fuel, alerts,
                hibernateWork, events, auth, clock);
        this.simulation.setDispatcherBeat(presence::touch);

        this.incidents = new IncidentService(incidentRepository, requestRepository, vesselRepository,
                voyageRepository, userRepository, alerts, audit, hibernateWork, events, auth,
                presence::previousPresence);
        this.chat = new ChatService(new HibernateChatRepository(sessionFactory), vesselRepository,
                incidentRepository, requestRepository, events, auth);
        this.poller = new ChangePoller(new JdbcChangeStampRepository(db), chat::messagesAfter, events);
        this.status = new StatusService(auth, areaRepository, simulation, poller::isDatabaseReachable);

        this.reports = new ReportService(reportRepository, voyageRepository, alertRepository, incidentRepository,
                auth);
        this.settings = new SettingsService(settingsRepository, reportRepository, jdbcWork, auth, jdbcAudit);

        events.subscribe(voyages);
        events.subscribe(conflicts);
    }

    /** Starts the reminder heartbeat (FR-82). */
    public void start() {
        simulation.startHeartbeat();
    }

    /** Starts watching the database for changes from other windows, once per session (FR-43, NFR-02). */
    public void startChangePolling() {
        poller.start();
    }

    /** Returns whether the change poller is running, that is, between login and logout. */
    public boolean isPollingChanges() {
        return poller.isRunning();
    }

    /** Logs the current user out (FR-06). */
    public void logout() {
        stopChangePolling();
        stopClockIfAllowed();
        auth.logout();
    }

    private void stopChangePolling() {
        try {
            poller.stop();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "The change poller did not stop cleanly", e);
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        stopChangePolling();
        stopClockIfAllowed();
        try {
            simulation.shutdownHeartbeat();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "The heartbeat did not shut down cleanly", e);
        }
        if (ownsSessionFactory) {
            try {
                sessionFactory.close();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "The session factory did not close cleanly", e);
            }
        }
    }

    private void stopClockIfAllowed() {
        User user = auth.currentUser();
        if (simulation.isRunning() && user != null && user.hasRole(Role.DISPATCHER)) {
            try {
                simulation.stop();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "The simulated clock did not stop cleanly", e);
            }
        }
    }

    /** Returns the publisher that carries events from services to listeners. */
    public FleetEventPublisher events() {
        return events;
    }

    /** Returns the login service. */
    public AuthService auth() {
        return auth;
    }

    /** Returns the service that creates the first Administrator. */
    public AdminBootstrap bootstrap() {
        return bootstrap;
    }

    /** Returns the account service. */
    public UserService users() {
        return users;
    }

    /** Returns the vessel service. */
    public VesselService vessels() {
        return vessels;
    }

    /** Returns the port service. */
    public PortService ports() {
        return ports;
    }

    /** Returns the restricted-area service. */
    public RestrictedAreaService areas() {
        return areas;
    }

    /** Returns the fleet data import service. */
    public ImportService imports() {
        return imports;
    }

    /** Returns the read-only service behind the live map. */
    public MapService map() {
        return map;
    }

    /** Returns the routing service. */
    public RoutingService routing() {
        return routing;
    }

    /** Returns the fuel service. */
    public FuelService fuel() {
        return fuel;
    }

    /** Returns the voyage service. */
    public VoyageService voyages() {
        return voyages;
    }

    /** Returns the conflict detection service. */
    public ConflictDetectionService conflicts() {
        return conflicts;
    }

    /** Returns the simulated clock. */
    public SimulationService simulation() {
        return simulation;
    }

    /** Returns the alert service. */
    public AlertService alerts() {
        return alerts;
    }

    /** Returns the incident and help-request service. */
    public IncidentService incidents() {
        return incidents;
    }

    /** Returns the chat service. */
    public ChatService chat() {
        return chat;
    }

    /** Returns the report service. */
    public ReportService reports() {
        return reports;
    }

    /** Returns the settings and snapshot service. */
    public SettingsService settings() {
        return settings;
    }

    /** Returns the service behind the status bar. */
    public StatusService status() {
        return status;
    }

    /** Returns the audit log service. */
    public AuditService audit() {
        return audit;
    }
}
