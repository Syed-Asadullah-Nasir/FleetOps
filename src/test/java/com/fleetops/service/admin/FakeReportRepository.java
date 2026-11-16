package com.fleetops.service.admin;

import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.repository.ReportRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** An in-memory {@link ReportRepository} for service tests. */
class FakeReportRepository extends ListRepository<Report> implements ReportRepository {

    final ListRepository<SettingsSnapshot> snapshots =
            new ListRepository<>(SettingsSnapshot::getSnapshotId, SettingsSnapshot::setSnapshotId);
    /** How many times a report or snapshot was stored. */
    int writes;

    FakeReportRepository() {
        super(Report::getReportId, Report::setReportId);
    }

    @Override
    public Report save(Report report) {
        writes++;
        return super.save(report);
    }

    @Override
    public void saveReport(Report report) {
        save(report);
    }

    @Override
    public void saveSnapshot(SettingsSnapshot snapshot) {
        writes++;
        snapshots.save(snapshot);
    }

    @Override
    public Optional<SettingsSnapshot> findSnapshot(int snapshotId) {
        return snapshots.findById(snapshotId);
    }

    @Override
    public List<SettingsSnapshot> findAllSnapshots() {
        return new ArrayList<>(snapshots.items);
    }
}
