package com.autotriage.domain.repository;

import com.autotriage.domain.ServiceDeploymentEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository("domainServiceDeploymentRepository")
public interface ServiceDeploymentRepository extends JpaRepository<ServiceDeploymentEntity, Long> {

    List<ServiceDeploymentEntity> findByServiceAndDeployedAtAfterOrderByDeployedAtDesc(
            String service, Instant deployedAt);

    List<ServiceDeploymentEntity> findTop5ByServiceOrderByDeployedAtDesc(String service);

    List<ServiceDeploymentEntity> findByDeployedAtAfterOrderByDeployedAtDesc(Instant deployedAt);
}
