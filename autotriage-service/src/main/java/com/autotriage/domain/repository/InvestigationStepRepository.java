package com.autotriage.domain.repository;

import com.autotriage.domain.InvestigationStepEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InvestigationStepRepository extends JpaRepository<InvestigationStepEntity, Long> {

    List<InvestigationStepEntity> findByIncidentIdOrderByStepNumberAsc(String incidentId);

    int countByIncidentId(String incidentId);
}
