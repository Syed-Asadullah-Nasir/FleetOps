package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UserRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.auth.AuthService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

@Tag("unit")
class VesselServiceTest {

    /** Water from (24, 51) to (27, 57); 0.01 degree of latitude is 0.6 NM. */
    private static final NavigableArea WATER = new NavigableArea("Gulf",
            List.of(new GeoPoint(24, 51), new GeoPoint(24, 57), new GeoPoint(27, 57), new GeoPoint(27, 51)));
    private static final GeoPoint IN_WATER = new GeoPoint(25, 54);
    private static final GeoPoint ON_LAND = new GeoPoint(28, 54);

    private User admin;
    private User dispatcher;
    private User omar;
    private User otherOperator;
    private VesselRepository vessels;
    private VoyageRepository voyages;
    private UserRepository users;
    private PortRepository ports;
    private AuthService auth;
    private VesselService service;
    private final List<Vessel> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        admin = user(1, "ada", Role.ADMINISTRATOR);
        dispatcher = user(2, "dina", Role.DISPATCHER);
        omar = user(3, "omar", Role.VESSEL_OPERATOR);
        otherOperator = user(4, "olga", Role.VESSEL_OPERATOR);
        vessels = mock(VesselRepository.class);
        voyages = mock(VoyageRepository.class);
        users = mock(UserRepository.class);
        ports = mock(PortRepository.class);
        auth = mock(AuthService.class);
        SettingsRepository settings = mock(SettingsRepository.class);
        service = new VesselService(vessels, voyages, users, ports, new PositionCheck(settings), auth);
        when(auth.currentUser()).thenReturn(admin);
        when(ports.getNavigableArea()).thenReturn(WATER);
        when(vessels.findAll()).thenReturn(stored);
        when(vessels.save(any(Vessel.class))).thenAnswer(call -> call.getArgument(0));
        when(voyages.findByVessel(any(Integer.class))).thenReturn(List.of());
    }

    private static User user(int id, String name, Role role) {
        User u = new User(name, "h", name, role);
        u.setUserId(id);
        return u;
    }

    private static Vessel draft(String code, String name) {
        Vessel v = new Vessel(code, name, "crude oil", 1000, 500, 0.3, 14, IN_WATER);
        v.setHeading(90);
        return v;
    }

    private Vessel existing(int id, String code, String name) {
        Vessel v = draft(code, name);
        v.setVesselId(id);
        stored.add(v);
        when(vessels.findById(id)).thenReturn(Optional.of(v));
        when(vessels.findByCode(code)).thenReturn(v);
        return v;
    }

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    // ----- addVessel (FR-07) -----

    @Test
    void addVesselSavesAnIdleVesselWithAllDetails() {
        Vessel draft = draft(" MV-1 ", " Aurora ");
        draft.setVesselId(77);

        Vessel saved = service.addVessel(draft);

        assertEquals("MV-1", saved.getCode());
        assertEquals("Aurora", saved.getName());
        assertEquals("crude oil", saved.getCargoType());
        assertEquals(500.0, saved.getFuelCurrentT());
        assertEquals(1000.0, saved.getFuelCapacityT());
        assertEquals(0.3, saved.getFuelBurnPerNm());
        assertEquals(14.0, saved.getSpeedKnots());
        assertEquals(90.0, saved.getHeading());
        assertSame(IN_WATER, saved.getPosition());
        assertEquals(VesselStatus.IDLE, saved.getStatus());
        assertEquals(0, saved.getVesselId(), "the id of the draft is ignored");
    }

    @Test
    void capacityAndOwnBurnRateMayBeUnknown() {
        Vessel draft = draft("MV-1", "Aurora");
        draft.setFuelCapacityT(null);
        draft.setFuelBurnPerNm(null);

        Vessel saved = service.addVessel(draft);

        assertNull(saved.getFuelCapacityT());
        assertNull(saved.getFuelBurnPerNm(), "the system default burn rate applies");
    }

    @Test
    void aNewVesselMayBeRetiredButNotGivenASystemStatus() {
        Vessel retired = draft("MV-1", "Old");
        retired.setStatus(VesselStatus.RETIRED);
        assertEquals(VesselStatus.RETIRED, service.addVessel(retired).getStatus());

        for (VesselStatus systemOnly : new VesselStatus[] {VesselStatus.ON_VOYAGE, VesselStatus.HELD,
                VesselStatus.UNDER_ASSISTANCE, VesselStatus.POSITION_INVALID}) {
            Vessel v = draft("MV-2", "New");
            v.setStatus(systemOnly);
            assertField("status", () -> service.addVessel(v));
        }
    }

    @Test
    void addVesselRejectsMissingOrInvalidDetails() {
        assertField("code", () -> service.addVessel(draft(" ", "A")));
        assertField("code", () -> service.addVessel(draft("C".repeat(21), "A")));
        assertField("name", () -> service.addVessel(draft("MV-1", null)));
        Vessel noCargo = draft("MV-1", "A");
        noCargo.setCargoType("");
        assertField("cargoType", () -> service.addVessel(noCargo));
        Vessel negativeFuel = draft("MV-1", "A");
        negativeFuel.setFuelCurrentT(-1);
        assertField("fuelCurrentT", () -> service.addVessel(negativeFuel));
        Vessel tooMuchFuel = draft("MV-1", "A");
        tooMuchFuel.setFuelCurrentT(1001);
        assertField("fuelCurrentT", () -> service.addVessel(tooMuchFuel));
        Vessel fast = draft("MV-1", "A");
        fast.setSpeedKnots(1000);
        assertField("speedKnots", () -> service.addVessel(fast));
        Vessel heading = draft("MV-1", "A");
        heading.setHeading(360.5);
        assertField("heading", () -> service.addVessel(heading));
        Vessel zeroBurn = draft("MV-1", "A");
        zeroBurn.setFuelBurnPerNm(0.0);
        assertField("fuelBurnPerNm", () -> service.addVessel(zeroBurn));
        Vessel noPosition = draft("MV-1", "A");
        noPosition.setPosition(null);
        assertField("position", () -> service.addVessel(noPosition));
        verify(vessels, never()).save(any());
    }

    @Test
    void addVesselRejectsAPositionOutsideTheWater() {
        Vessel onLand = draft("MV-1", "Aurora");
        onLand.setPosition(ON_LAND);

        ValidationException e = assertThrows(ValidationException.class, () -> service.addVessel(onLand));

        assertEquals("position", e.getField());
        assertTrue(e.getMessage().contains("NM outside the navigable water"), e.getMessage());
    }

    @Test
    void aPositionJustOutsideWithinTheToleranceIsAccepted() {
        Vessel nearShore = draft("MV-1", "Aurora");
        nearShore.setPosition(new GeoPoint(27.005, 54)); // about 0.3 NM outside, tolerance 0.5 NM

        assertEquals("MV-1", service.addVessel(nearShore).getCode());
    }

    @Test
    void withoutNavigableWaterPositionsCannotBeCheckedAndAreAccepted() {
        when(ports.getNavigableArea()).thenReturn(null);
        Vessel onLand = draft("MV-1", "Aurora");
        onLand.setPosition(ON_LAND);

        assertEquals(ON_LAND, service.addVessel(onLand).getPosition());
    }

    @Test
    void addVesselRejectsATakenIdOrName() {
        existing(1, "MV-1", "Aurora");

        assertField("code", () -> service.addVessel(draft("MV-1", "Other")));
        assertField("name", () -> service.addVessel(draft("MV-2", "AURORA")));
    }

    // ----- updateVessel (FR-08, FR-71) -----

    @Test
    void updateVesselChangesTheDetailsAndKeepsTheStatus() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.ON_VOYAGE);
        Vessel changes = draft("MV-1", "Aurora II");
        changes.setFuelCurrentT(400);
        changes.setStatus(VesselStatus.RETIRED);

        Vessel saved = service.updateVessel(1, changes);

        assertEquals("Aurora II", saved.getName());
        assertEquals(400.0, saved.getFuelCurrentT());
        assertEquals(VesselStatus.ON_VOYAGE, saved.getStatus(), "the status is not edited here");
    }

    @Test
    void correctingAnInvalidPositionMakesTheVesselIdleAgain() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.POSITION_INVALID);

        assertEquals(VesselStatus.IDLE, service.updateVessel(1, draft("MV-1", "Aurora")).getStatus());
    }

    @Test
    void updateVesselRejectsAnotherVesselsIdOrNameAndAnUnknownVessel() {
        existing(1, "MV-1", "Aurora");
        existing(2, "MV-2", "Borealis");

        assertField("code", () -> service.updateVessel(1, draft("MV-2", "Aurora")));
        assertField("name", () -> service.updateVessel(1, draft("MV-1", "Borealis")));
        assertField("vesselId", () -> service.updateVessel(99, draft("MV-9", "Nine")));
        assertEquals("Aurora", service.updateVessel(1, draft("MV-1", "Aurora")).getName(), "keeping its own ID and name");
    }

    // ----- assignOperator (FR-05) -----

    @Test
    void anActiveVesselOperatorCanBeLinkedAndUnlinked() {
        Vessel v = existing(1, "MV-1", "Aurora");
        when(users.findById(3)).thenReturn(Optional.of(omar));

        service.assignOperator(1, 3);
        assertSame(omar, v.getOperator());

        service.assignOperator(1, 0);
        assertNull(v.getOperator());
    }

    @Test
    void onlyAnActiveVesselOperatorWithoutAnotherVesselCanBeLinked() {
        existing(1, "MV-1", "Aurora");
        Vessel other = existing(2, "MV-2", "Borealis");
        other.setOperator(otherOperator);
        User inactive = user(5, "ivan", Role.VESSEL_OPERATOR);
        inactive.setActive(false);
        when(users.findById(2)).thenReturn(Optional.of(dispatcher));
        when(users.findById(4)).thenReturn(Optional.of(otherOperator));
        when(users.findById(5)).thenReturn(Optional.of(inactive));
        when(vessels.findByOperator(4)).thenReturn(other);

        assertField("userId", () -> service.assignOperator(1, 99));
        assertField("userId", () -> service.assignOperator(1, 2));
        assertField("userId", () -> service.assignOperator(1, 5));
        ValidationException taken = assertThrows(ValidationException.class, () -> service.assignOperator(1, 4));
        assertTrue(taken.getMessage().contains("MV-2"), taken.getMessage());
        assertField("vesselId", () -> service.assignOperator(99, 4));
    }

    @Test
    void reassigningTheSameOperatorToTheSameVesselIsAllowed() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setOperator(omar);
        when(users.findById(3)).thenReturn(Optional.of(omar));
        when(vessels.findByOperator(3)).thenReturn(v);

        service.assignOperator(1, 3);

        assertSame(omar, v.getOperator());
    }

    @Test
    void aRetiredVesselCannotGetAnOperator() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.RETIRED);
        when(users.findById(3)).thenReturn(Optional.of(omar));

        assertField("vesselId", () -> service.assignOperator(1, 3));
    }

    // ----- updatePosition (FR-71) -----

    @Test
    void anOperatorMovesTheirOwnVessel() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setOperator(omar);
        when(auth.currentUser()).thenReturn(omar);
        GeoPoint next = new GeoPoint(25.5, 54.5);

        service.updatePosition(1, next);

        assertSame(next, v.getPosition());
        verify(vessels).save(v);
    }

    @Test
    void anOperatorCannotMoveAnotherVesselOrAVesselWithoutOperator() {
        Vessel v = existing(1, "MV-1", "Aurora");
        existing(2, "MV-2", "Borealis");
        v.setOperator(otherOperator);
        when(auth.currentUser()).thenReturn(omar);

        assertThrows(AccessDeniedException.class, () -> service.updatePosition(1, IN_WATER));
        assertThrows(AccessDeniedException.class, () -> service.updatePosition(2, IN_WATER));
    }

    @Test
    void aPositionOutsideTheWaterIsRejectedForOperatorsAndAdministrators() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setOperator(omar);
        when(auth.currentUser()).thenReturn(omar);
        assertField("position", () -> service.updatePosition(1, ON_LAND));
        when(auth.currentUser()).thenReturn(admin);
        assertField("position", () -> service.updatePosition(1, ON_LAND));
        assertField("position", () -> service.updatePosition(1, null));
        assertSame(IN_WATER, v.getPosition());
    }

    @Test
    void anAdministratorCorrectsAnInvalidPositionAndTheVesselBecomesIdle() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.POSITION_INVALID);

        service.updatePosition(1, new GeoPoint(25.2, 54.2));

        assertEquals(VesselStatus.IDLE, v.getStatus());
    }

    @Test
    void aRetiredVesselCannotBeMovedAndDispatchersMayNotMoveVessels() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.RETIRED);
        assertField("vesselId", () -> service.updatePosition(1, IN_WATER));
        when(auth.currentUser()).thenReturn(dispatcher);
        assertThrows(AccessDeniedException.class, () -> service.updatePosition(1, IN_WATER));
    }

    // ----- retire (FR-09, FR-76) -----

    @Test
    void retireKeepsTheVesselWithTheStatusRetired() {
        Vessel v = existing(1, "MV-1", "Aurora");
        when(voyages.findByVessel(1)).thenReturn(List.of(voyage(VoyageStatus.COMPLETED), voyage(VoyageStatus.CANCELLED)));

        service.retire(1);

        assertEquals(VesselStatus.RETIRED, v.getStatus());
        verify(vessels).save(v);
        verify(vessels, never()).delete(any());
    }

    @Test
    void aVesselWithAnUnfinishedVoyageCannotBeRetired() {
        for (VoyageStatus open : new VoyageStatus[] {VoyageStatus.PLANNED, VoyageStatus.IN_TRANSIT, VoyageStatus.HELD,
                VoyageStatus.DIVERTED}) {
            Vessel v = existing(1, "MV-1", "Aurora");
            when(voyages.findByVessel(1)).thenReturn(List.of(voyage(VoyageStatus.COMPLETED), voyage(open)));
            assertField("vesselId", () -> service.retire(1));
            assertEquals(VesselStatus.IDLE, v.getStatus());
        }
    }

    @Test
    void retiringTwiceChangesNothingAndUnknownVesselsAreReported() {
        Vessel v = existing(1, "MV-1", "Aurora");
        v.setStatus(VesselStatus.RETIRED);

        service.retire(1);

        verify(vessels, never()).save(any());
        assertField("vesselId", () -> service.retire(99));
    }

    private static Voyage voyage(VoyageStatus status) {
        Voyage voyage = new Voyage();
        voyage.setStatus(status);
        return voyage;
    }

    // ----- searchVessels (FR-10) and vesselOfOperator (FR-85) -----

    @Test
    void searchFiltersByNameStatusAndCargoAndSortsByName() {
        existing(1, "MV-1", "Cygnus").setCargoType("LNG");
        existing(2, "MV-2", "aurora").setCargoType("crude oil");
        Vessel kite = existing(3, "MV-3", "Kite");
        kite.setCargoType("LNG");
        kite.setStatus(VesselStatus.RETIRED);

        assertEquals(List.of("aurora", "Cygnus", "Kite"), names(service.searchVessels(null, null, null)));
        assertEquals(List.of("Cygnus", "Kite"), names(service.searchVessels(" ", null, "lng")));
        assertEquals(List.of("Kite"), names(service.searchVessels(null, VesselStatus.RETIRED, null)));
        assertEquals(List.of("aurora"), names(service.searchVessels("AUR", null, "")));
        when(auth.currentUser()).thenReturn(dispatcher);
        assertEquals(3, service.searchVessels(null, null, null).size());
        when(auth.currentUser()).thenReturn(omar);
        assertThrows(AccessDeniedException.class, () -> service.searchVessels(null, null, null));
    }

    private static List<String> names(List<Vessel> list) {
        return list.stream().map(Vessel::getName).toList();
    }

    @Test
    void anOperatorSeesTheirOwnVesselOrNullButNotAnotherOperatorsVessel() {
        Vessel v = existing(1, "MV-1", "Aurora");
        when(vessels.findByOperator(3)).thenReturn(v);
        when(auth.currentUser()).thenReturn(omar);

        assertSame(v, service.vesselOfOperator(3));
        assertThrows(AccessDeniedException.class, () -> service.vesselOfOperator(4));
        when(auth.currentUser()).thenReturn(dispatcher);
        assertNull(service.vesselOfOperator(4));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.vesselOfOperator(3));
    }

    @Test
    void administratorOnlyActionsAreRefusedForOtherRoles() {
        existing(1, "MV-1", "Aurora");
        when(auth.currentUser()).thenReturn(dispatcher);

        assertThrows(AccessDeniedException.class, () -> service.addVessel(draft("MV-2", "B")));
        assertThrows(AccessDeniedException.class, () -> service.updateVessel(1, draft("MV-1", "A")));
        assertThrows(AccessDeniedException.class, () -> service.assignOperator(1, 3));
        assertThrows(AccessDeniedException.class, () -> service.retire(1));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.addVessel(draft("MV-2", "B")));
        verify(vessels, never()).save(any());
    }

    @Test
    void constructorArgumentsAreRequired() {
        PositionCheck check = new PositionCheck(mock(SettingsRepository.class));
        assertThrows(NullPointerException.class, () -> new VesselService(null, voyages, users, ports, check, auth));
        assertThrows(NullPointerException.class, () -> new VesselService(vessels, null, users, ports, check, auth));
        assertThrows(NullPointerException.class, () -> new VesselService(vessels, voyages, null, ports, check, auth));
        assertThrows(NullPointerException.class, () -> new VesselService(vessels, voyages, users, null, check, auth));
        assertThrows(NullPointerException.class, () -> new VesselService(vessels, voyages, users, ports, null, auth));
        assertThrows(NullPointerException.class, () -> new VesselService(vessels, voyages, users, ports, check, null));
        assertThrows(NullPointerException.class, () -> service.addVessel(null));
        assertThrows(NullPointerException.class, () -> service.updateVessel(1, null));
    }
}
