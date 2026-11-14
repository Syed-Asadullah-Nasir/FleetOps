package com.fleetops.repository;

import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import java.util.List;
import java.util.Optional;

/**
 * Storage of generated reports and settings snapshots (FR-61 to FR-65).
 *
 * <p>The payload of both is already serialized by the service (NFR-24); the repository only
 * stores and returns the bytes.
 */
public interface ReportRepository extends Repository<Report, Integer> {

    /**
     * Stores a report. A new report (id 0) is inserted and receives its id.
     *
     * @param report the report; {@code getGeneratedBy()} must be a saved user
     */
    void saveReport(Report report);

    /**
     * Stores a settings snapshot. A new snapshot (id 0) is inserted and receives its id.
     *
     * @param snapshot the snapshot; {@code getCreatedBy()} must be a saved user
     */
    void saveSnapshot(SettingsSnapshot snapshot);

    /**
     * Finds a snapshot so that it can be restored (FR-64). The catalog does not list this method,
     * but restoring a snapshot from the database needs it.
     *
     * @param snapshotId the snapshot id
     * @return the snapshot, or empty if there is none with this id
     */
    Optional<SettingsSnapshot> findSnapshot(int snapshotId);

    /**
     * Returns all snapshots so that the Administrator can choose one to restore (FR-64). The
     * catalog does not list this method.
     *
     * @return the snapshots, oldest first, possibly empty
     */
    List<SettingsSnapshot> findAllSnapshots();
}
