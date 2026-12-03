package com.fleetops.repository;

import com.fleetops.domain.model.AssistanceRequest;
import java.util.List;

/** Storage of assistance requests (FR-49 to FR-51, FR-82). */
public interface AssistanceRequestRepository extends Repository<AssistanceRequest, Integer> {

    /** Returns the requests that are not resolved yet, that is, OPEN, ACKNOWLEDGED or IN_PROGRESS. */
    List<AssistanceRequest> findOpen();

    /** Returns all requests of a vessel, including closed ones. */
    List<AssistanceRequest> findByVessel(int vesselId);
}
