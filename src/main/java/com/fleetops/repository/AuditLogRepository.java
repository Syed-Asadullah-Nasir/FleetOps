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
}
