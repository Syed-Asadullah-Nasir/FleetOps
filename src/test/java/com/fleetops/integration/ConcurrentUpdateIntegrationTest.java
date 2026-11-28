package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.RoutingService;
import com.fleetops.service.voyage.VoyageService;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * FR-83 on the real schema: two users change the same voyage, alert, incident, help request or restricted area at
 * the same time; the second save is rejected with {@link ConcurrentUpdateException} ("please reload"), the first
 * change is the one that is stored, and after a reload the second user can act. Every user works in a window of
 * their own ({@link FleetWorld}), as two programs on one database.
 */
@Tag("integration")
class ConcurrentUpdateIntegrationTest {

    private FleetWorld world;
    private AppContext dina;
    private AppContext dave;

    @BeforeEach
    void setUp() throws Exception {
        world = FleetWorld.create();
        dina = world.open("dina");
        dave = world.open("dave");
    }

    @AfterEach
    void tearDown() {
        world.close();
    }

    private static <T> T only(List<T> items) {
        assertEquals(1, items.size(), items.toString());
        return items.get(0);
    }

    private Alert noRouteAlertSeenBy(AppContext window, int vesselId) {
        return only(window.alerts().listAlerts(AlertType.NO_ROUTE, null, vesselId, null));
    }

    @Test
    void twoDispatchersHandlingTheSameAlertTheSecondIsRejectedAndTheFirstStands() {
        world.createHormuzZone();
        int cygnus = world.vessel("MV-3").getVesselId();
        dina.voyages().planVoyage(cygnus, 0, world.port("MCT-1").getPortId(), FleetWorld.START);
        Alert seenByDina = noRouteAlertSeenBy(dina, cygnus);
        Alert seenByDave = noRouteAlertSeenBy(dave, cygnus);

        dina.alerts().acknowledge(seenByDina.getAlertId(), seenByDina.getVersion(), "Looking at it");

        assertThrows(ConcurrentUpdateException.class,
                () -> dave.alerts().resolve(seenByDave.getAlertId(), seenByDave.getVersion(), "Done"));
        Alert stored = noRouteAlertSeenBy(dave, cygnus);
        assertEquals(AlertStatus.ACKNOWLEDGED, stored.getStatus());
        assertEquals("dina", stored.getHandledBy().getUsername());

        dave.alerts().resolve(stored.getAlertId(), stored.getVersion(), "Done after reloading");
        assertEquals(AlertStatus.RESOLVED,
                only(dave.alerts().listAlerts(AlertType.NO_ROUTE, null, cygnus, AlertStatus.RESOLVED)).getStatus());
    }

    private Incident reportIncidentAsOlga() {
        Incident draft = new Incident();
        draft.setIncidentType(IncidentType.MECHANICAL);
        draft.setSeverity(IncidentSeverity.HIGH);
        draft.setDescription("Engine overheating");
        return world.open("olga").incidents().reportIncident(draft);
    }

    @Test
    void twoDispatchersAnsweringTheSameIncidentTheSecondIsRejectedAndTheFirstStands() {
        int incidentId = reportIncidentAsOlga().getIncidentId();
        Incident seenByDina = only(dina.incidents().listIncidents(null, null, null));
        Incident seenByDave = only(dave.incidents().listIncidents(null, null, null));

        dina.incidents().respondToIncident(incidentId, seenByDina.getVersion(), "Tug on the way");

        assertThrows(ConcurrentUpdateException.class,
                () -> dave.incidents().updateIncidentStatus(incidentId, seenByDave.getVersion(), IncidentStatus.RESOLVED));
        Incident stored = only(dave.incidents().listIncidents(null, null, null));
        assertEquals(IncidentStatus.ACKNOWLEDGED, stored.getStatus());
        assertEquals("Tug on the way", stored.getResponse());
        assertNull(stored.getResolvedAt());

        dave.incidents().updateIncidentStatus(incidentId, stored.getVersion(), IncidentStatus.RESOLVED);
        assertEquals(IncidentStatus.RESOLVED, only(dave.incidents().listIncidents(null, null, null)).getStatus());
    }

    @Test
    void twoDispatchersTakingTheSameHelpRequestTheSecondIsRejectedAndTheFirstStands() {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(AssistanceType.TOWING);
        int requestId = world.open("olga").incidents().requestAssistance(draft).getRequestId();
        AssistanceRequest seenByDina = only(dina.incidents().listRequests(null, null));
        AssistanceRequest seenByDave = only(dave.incidents().listRequests(null, null));

        dina.incidents().assignToMe(requestId, seenByDina.getVersion());

        assertThrows(ConcurrentUpdateException.class, () -> dave.incidents().assignToMe(requestId, seenByDave.getVersion()));
        AssistanceRequest stored = only(dave.incidents().listRequests(null, null));
        assertEquals("dina", stored.getAssignedTo().getUsername());

        dave.incidents().respondToRequest(requestId, stored.getVersion(), "Dina's tug is coming");
        assertEquals("Dina's tug is coming", only(dave.incidents().listRequests(null, null)).getResponse());
    }

    @Test
    void twoAdministratorsEditingTheSameRestrictedAreaTheSecondIsRejectedAndTheFirstStands() {
        int areaId = world.createHormuzZone().getAreaId();
        AppContext ada = world.open("ada");
        AppContext alan = world.open("alan");
        RestrictedArea adasCopy = ada.areas().getArea(areaId);
        RestrictedArea alansCopy = alan.areas().getArea(areaId);

        adasCopy.setDescription("Blockade extended until Friday");
        ada.areas().update(adasCopy, true);
        alansCopy.setDescription("Blockade lifted");

        assertThrows(ConcurrentUpdateException.class, () -> alan.areas().update(alansCopy, true));
        RestrictedArea stored = alan.areas().getArea(areaId);
        assertEquals("Blockade extended until Friday", stored.getDescription());

        stored.setDescription("Blockade lifted");
        alan.areas().update(stored, true);
        assertEquals("Blockade lifted", ada.areas().getArea(areaId).getDescription());
    }

    /**
     * A {@link VoyageRepository} that lets another user change the voyage right after this one has read it, the
     * moment two saves really overlap: the read and the write of the first user are in one transaction, and the
     * second user's whole change is committed in between, from another thread (another connection).
     */
    private static VoyageRepository readThenLetOtherUserSave(VoyageRepository real, Runnable otherUser) {
        AtomicBoolean done = new AtomicBoolean();
        return (VoyageRepository) Proxy.newProxyInstance(VoyageRepository.class.getClassLoader(),
                new Class<?>[] {VoyageRepository.class}, (proxy, method, args) -> {
                    Object result;
                    try {
                        result = method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                    if (method.getName().equals("findById") && done.compareAndSet(false, true)) {
                        AtomicReference<Throwable> failure = new AtomicReference<>();
                        Thread other = new Thread(() -> {
                            try {
                                otherUser.run();
                            } catch (Throwable t) {
                                failure.set(t);
                            }
                        }, "second-user");
                        other.start();
                        other.join(30_000);
                        if (failure.get() != null) {
                            throw new AssertionError("the second user's change failed", failure.get());
                        }
                    }
                    return result;
                });
    }

    @Test
    void whenTwoDispatchersSaveTheSameVoyageAtOnceTheSecondSaveIsRejectedAndTheFirstStands() {
        int voyageId = dave.voyages().planVoyage(world.vessel("MV-3").getVesselId(), 0, world.port("DOH-1").getPortId(),
                FleetWorld.START).getVoyageId();
        HibernateVoyageRepository realVoyages = new HibernateVoyageRepository(world.db().sessionFactory());
        VoyageRepository racing = readThenLetOtherUserSave(realVoyages, () -> dave.voyages().cancel(voyageId));
        JdbcSettingsRepository settings = new JdbcSettingsRepository(world.db().databaseManager());
        HibernateRestrictedAreaRepository areas = new HibernateRestrictedAreaRepository(world.db().sessionFactory());
        HibernatePortRepository ports = new HibernatePortRepository(world.db().sessionFactory());
        PositionCheck positions = new PositionCheck(settings);
        VoyageService dinasVoyages = new VoyageService(racing, new HibernateVesselRepository(world.db().sessionFactory()),
                ports, new RoutingService(areas, ports, positions, dina.auth()), new FuelService(settings, dina.auth()),
                new AuditService(new HibernateAuditLogRepository(world.db().sessionFactory()), dina.auth()), positions,
                new HibernateUnitOfWork(world.db().sessionFactory()), new FleetEventPublisher(), dina.auth());

        assertThrows(ConcurrentUpdateException.class, () -> dinasVoyages.hold(voyageId));

        Voyage stored = realVoyages.findById(voyageId).orElseThrow();
        assertEquals(VoyageStatus.CANCELLED, stored.getStatus(), "Dave's cancellation, saved first, stands");
        assertNotNull(stored.getHistory());
        assertEquals(0, stored.getHistory().stream().filter(e -> e.getEventType().name().equals("HELD")).count(),
                "nothing of Dina's rejected hold was written");
    }

    @Test
    void aVoyageEditedFromAScreenThatIsOutOfDateIsRejectedAndTheOtherChangeStands() {
        int voyageId = dave.voyages().planVoyage(world.vessel("MV-3").getVesselId(), 0, world.port("DOH-1").getPortId(),
                FleetWorld.START).getVoyageId();
        Voyage seenByDina = dina.voyages().listVoyages().stream().filter(v -> v.getVoyageId() == voyageId).findFirst()
                .orElseThrow();
        int versionDinaSaw = seenByDina.getVersion();

        dave.voyages().hold(voyageId, versionDinaSaw);

        assertThrows(ConcurrentUpdateException.class, () -> dina.voyages().cancel(voyageId, versionDinaSaw));
        Voyage stored = dina.voyages().listVoyages().stream().filter(v -> v.getVoyageId() == voyageId).findFirst()
                .orElseThrow();
        assertEquals(VoyageStatus.HELD, stored.getStatus(), "Dave's hold stands; Dina's cancellation was not applied");

        dina.voyages().cancel(voyageId, stored.getVersion());
        assertEquals(VoyageStatus.CANCELLED, dina.voyages().listVoyages().stream()
                .filter(v -> v.getVoyageId() == voyageId).findFirst().orElseThrow().getStatus(),
                "after reloading, Dina's action works");
    }
}
