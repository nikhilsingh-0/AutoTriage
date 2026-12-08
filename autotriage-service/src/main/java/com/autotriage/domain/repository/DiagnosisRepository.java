package com.autotriage.domain.repository;

import com.autotriage.domain.DiagnosisEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DiagnosisRepository extends JpaRepository<DiagnosisEntity, Long> {

    Optional<DiagnosisEntity> findByIncident_Id(String incidentId);

    boolean existsByIncident_Id(String incidentId);

    void deleteByIncident_Id(String incidentId);
}
