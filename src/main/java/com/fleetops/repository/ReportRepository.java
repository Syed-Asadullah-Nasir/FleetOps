package com.fleetops.repository;

import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import java.util.List;
import java.util.Optional;

/** Storage of generated reports and settings snapshots (FR-61 to FR-65). */
public interface ReportRepository extends Repository<Report, Integer> {

    /** Stores a report. */
    void saveReport(Report report);

    /** Stores a settings snapshot. */
    void saveSnapshot(SettingsSnapshot snapshot);

    /** Finds a snapshot so that it can be restored (FR-64). */
    Optional<SettingsSnapshot> findSnapshot(int snapshotId);

    /** Returns all snapshots so that the Administrator can choose one to restore (FR-64). */
    List<SettingsSnapshot> findAllSnapshots();
}
