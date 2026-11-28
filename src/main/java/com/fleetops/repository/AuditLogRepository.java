package com.fleetops.repository;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import java.util.List;

/**
 * Storage of the audit log (NFR-13).
 */
public interface AuditLogRepository extends Repository<AuditLog, Integer> {

    /**
     * Returns the history of one record, for example all changes of one incident.
     *
     * @param type the kind of record
     * @param id the id of the record
     * @return the entries, oldest first, possibly empty
     */
    List<AuditLog> findByEntity(AuditEntityType type, int id);

    /**
     * Returns the newest entries, for the Audit Log tab (NFR-13).
     *
     * @param type only entries about this kind of record, or {@code null} for every kind
     * @param limit the most entries to return, at least 1
     * @return the entries, newest first, possibly empty
     */
    List<AuditLog> findRecent(AuditEntityType type, int limit);
}
