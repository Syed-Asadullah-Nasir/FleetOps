package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.port;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.ui.dispatcher.VoyageFilter.Status;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The status entries, the vessel and text filters, their combinations and the counts of the voyage list. */
@Tag("unit")
class VoyageFilterTest {

    private final Vessel aurora = named(1, "Aurora");
    private final Vessel borealis = named(2, "Borealis");
    private final Voyage planned = voyage(1, aurora, VoyageStatus.PLANNED, RouteStatus.ROUTED);
    private final Voyage plannedNoRoute = voyage(2, borealis, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
    private final Voyage inTransit = voyage(3, aurora, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
    private final Voyage diverted = voyage(4, borealis, VoyageStatus.DIVERTED, RouteStatus.OVERRIDDEN);
    private final Voyage held = voyage(5, aurora, VoyageStatus.HELD, RouteStatus.ROUTED);
    private final Voyage completed = voyage(6, borealis, VoyageStatus.COMPLETED, RouteStatus.OVERRIDDEN);
    private final Voyage cancelled = voyage(7, aurora, VoyageStatus.CANCELLED, RouteStatus.NO_ROUTE);
    private final List<Voyage> all = List.of(planned, plannedNoRoute, inTransit, diverted, held, completed, cancelled);
    /** An active alert on the in-transit voyage only. */
    private final Predicate<Voyage> alertOnInTransit = v -> v == inTransit;

    private static Vessel named(int id, String name) {
        Vessel v = vessel(id);
        v.setName(name);
        return v;
    }

    private Set<Integer> ids(VoyageFilter filter) {
        return Set.copyOf(filter.apply(all, alertOnInTransit).stream().map(Voyage::getVoyageId).toList());
    }

    private Set<Integer> ids(Status status) {
        return ids(VoyageFilter.DEFAULT.withStatus(status));
    }

    @Test
    void eachStatusEntryListsItsVoyages() {
        assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7), ids(Status.ALL));
        assertEquals(Set.of(1, 2, 3, 4, 5), ids(Status.ACTIVE), "planned, in transit, diverted and held");
        assertEquals(Set.of(1, 2), ids(Status.PLANNED));
        assertEquals(Set.of(3), ids(Status.IN_TRANSIT));
        assertEquals(Set.of(4), ids(Status.DIVERTED));
        assertEquals(Set.of(5), ids(Status.HELD));
        assertEquals(Set.of(2), ids(Status.NO_ROUTE), "the cancelled voyage without a route is finished");
        assertEquals(Set.of(6), ids(Status.COMPLETED));
        assertEquals(Set.of(7), ids(Status.CANCELLED));
        assertEquals(Set.of(4, 6), ids(Status.OVERRIDDEN), "finished or not");
        assertEquals(Set.of(2, 3, 5), ids(Status.NEEDS_ATTENTION), "no route, an active alert, held");
    }

    @Test
    void aFinishedVoyageNeverNeedsAttentionEvenWithAnAlertOnItsVessel() {
        assertFalse(Status.NEEDS_ATTENTION.matches(completed, true));
        assertFalse(Status.NEEDS_ATTENTION.matches(cancelled, true));
        assertTrue(Status.NEEDS_ATTENTION.matches(planned, true));
        assertFalse(Status.NEEDS_ATTENTION.matches(planned, false));
    }

    @Test
    void theVesselFilterKeepsOnlyThatVessel() {
        assertEquals(Set.of(1, 3, 5, 7), ids(VoyageFilter.DEFAULT.withStatus(Status.ALL).withVessel(1)));
        assertEquals(Set.of(), ids(VoyageFilter.DEFAULT.withVessel(99)));
    }

    @Test
    void theTextSearchesVesselOriginAndDestinationIgnoringCase() {
        VoyageFilter any = VoyageFilter.DEFAULT.withStatus(Status.ALL);
        assertEquals(Set.of(2, 4, 6), ids(any.withText("bOrEaLiS")), "vessel name");
        assertEquals(Set.of(3), ids(any.withText("mv-1").withStatus(Status.IN_TRANSIT)), "vessel code");
        assertEquals(7, ids(any.withText("doha")).size(), "origin port");
        assertEquals(7, ids(any.withText(" MUSC ")).size(), "destination port, trimmed");
        assertEquals(Set.of(), ids(any.withText("Kuwait")));
        assertEquals(7, ids(any.withText("")).size(), "an empty text keeps everything");
    }

    @Test
    void theTextFindsAPortOnlyInTheVoyagesThatUseIt() {
        Voyage toKuwait = voyage(8, aurora, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        toKuwait.setDestination(port(9, "Kuwait City", 29.4, 48.3));
        List<Voyage> withKuwait = List.of(planned, toKuwait);

        assertEquals(List.of(toKuwait), VoyageFilter.DEFAULT.withText("kuwait").apply(withKuwait, v -> false));
    }

    @Test
    void theFiltersCombine() {
        VoyageFilter filter = new VoyageFilter(Status.ACTIVE, 1, "muscat");
        assertEquals(Set.of(1, 3, 5), ids(filter), "Aurora's unfinished voyages to Muscat");
        assertEquals(Set.of(5), ids(filter.withStatus(Status.HELD)));
        assertEquals(Set.of(), ids(filter.withStatus(Status.DIVERTED)), "Borealis's voyage is not Aurora's");
        assertEquals(Set.of(), ids(filter.withText("borealis")));
    }

    @Test
    void theCountsFollowTheVesselAndTextButNotTheStatus() {
        Map<Status, Integer> counts = VoyageFilter.DEFAULT.counts(all, alertOnInTransit);
        assertEquals(7, counts.get(Status.ALL));
        assertEquals(5, counts.get(Status.ACTIVE));
        assertEquals(2, counts.get(Status.PLANNED));
        assertEquals(1, counts.get(Status.IN_TRANSIT));
        assertEquals(1, counts.get(Status.DIVERTED));
        assertEquals(1, counts.get(Status.HELD));
        assertEquals(1, counts.get(Status.NO_ROUTE));
        assertEquals(1, counts.get(Status.COMPLETED));
        assertEquals(1, counts.get(Status.CANCELLED));
        assertEquals(2, counts.get(Status.OVERRIDDEN));
        assertEquals(3, counts.get(Status.NEEDS_ATTENTION));

        Map<Status, Integer> aurora = VoyageFilter.DEFAULT.withStatus(Status.HELD).withVessel(1).counts(all, alertOnInTransit);
        assertEquals(4, aurora.get(Status.ALL), "only Aurora's voyages are counted");
        assertEquals(1, aurora.get(Status.PLANNED));
        assertEquals(0, aurora.get(Status.DIVERTED));
        for (Status s : Status.values()) {
            assertEquals(aurora.get(s), VoyageFilter.DEFAULT.withVessel(1).withStatus(s).apply(all, alertOnInTransit).size(),
                    "the count of " + s + " is what the entry lists");
        }
    }

    @Test
    void theLabelsShowTheCount() {
        assertEquals("Planned (3)", Status.PLANNED.label(3));
        assertEquals("Needs attention (0)", Status.NEEDS_ATTENTION.label(0));
        assertEquals("In transit", Status.IN_TRANSIT.label());
    }

    @Test
    void theDefaultIsTheActiveVoyagesOfEveryVessel() {
        assertEquals(Status.ACTIVE, VoyageFilter.DEFAULT.status());
        assertTrue(VoyageFilter.DEFAULT.isDefault());
        assertFalse(VoyageFilter.DEFAULT.withText("x").isDefault());
        assertFalse(VoyageFilter.DEFAULT.withVessel(1).isDefault());
        assertFalse(VoyageFilter.DEFAULT.withStatus(Status.ALL).isDefault());
        assertEquals("", VoyageFilter.DEFAULT.withText(null).text());
    }
}
