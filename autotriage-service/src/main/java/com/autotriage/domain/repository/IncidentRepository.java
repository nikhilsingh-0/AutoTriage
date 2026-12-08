package com.autotriage.domain.repository;

import com.autotriage.domain.IncidentEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IncidentRepository extends JpaRepository<IncidentEntity, String> {

    Optional<IncidentEntity> findFirstByAlertFingerprintAndStatusIn(
            String alertFingerprint, Collection<String> statuses);

    Optional<IncidentEntity> findFirstByAlertFingerprintAndStatusNot(
            String alertFingerprint, String status);

    List<IncidentEntity> findByStatus(String status);

    /**
     * Used by StaleIncidentSweeper to detect stranded DETECTED incidents
     * caused by dual-write partial failures (DB succeeded, Kafka publish failed).
     */
    List<IncidentEntity> findByStatusAndCreatedAtBefore(String status, Instant cutoffTime);

    /**
     * Filter incidents by service, status, or severity (Architecture Section 11).
     */
    @Query("""
        SELECT i FROM IncidentEntity i
        WHERE (:service IS NULL OR i.service = :service)
          AND (:status IS NULL OR i.status = :status)
          AND (:severity IS NULL OR i.severity = :severity)
        ORDER BY i.detectedAt DESC
    """)
    List<IncidentEntity> findWithFilters(
            @Param("service") String service,
            @Param("status") String status,
            @Param("severity") String severity);
}
