package com.fleetops.repository;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import java.util.List;

/** Storage of the audit log (NFR-13). */
public interface AuditLogRepository extends Repository<AuditLog, Integer> {

    /** Returns the history of one record, for example all changes of one incident. */
    List<AuditLog> findByEntity(AuditEntityType type, int id);

    /** Returns the newest entries, for the Audit Log tab (NFR-13). */
    List<AuditLog> findRecent(AuditEntityType type, int limit);
}
