package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Listing voyages for the voyage report (FR-61). */
@Tag("unit")
class VoyageServiceListTest extends VoyageServiceFixture {

    @BeforeEach
    void findAllReturnsTheStoredVoyages() {
        when(voyages.findAll()).thenAnswer(call -> List.copyOf(storedVoyages.values()));
    }

    @Test
    void administratorsAndDispatchersSeeEveryVoyageNewestFirst() {
        Voyage first = planWestToEast();
        service.cancel(first.getVoyageId());
        Voyage second = planWestToEast();

        assertEquals(List.of(second, first), service.listVoyages());
        when(auth.currentUser()).thenReturn(ADMIN);
        assertEquals(List.of(second, first), service.listVoyages());
    }

    @Test
    void anEmptyListIsNotAnError() {
        assertTrue(service.listVoyages().isEmpty());
    }

    @Test
    void vesselOperatorsMayNotListVoyages() {
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertThrows(AccessDeniedException.class, () -> service.listVoyages());
    }
}
