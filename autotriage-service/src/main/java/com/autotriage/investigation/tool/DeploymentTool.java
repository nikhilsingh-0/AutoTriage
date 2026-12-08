package com.autotriage.investigation.tool;

import com.autotriage.domain.ServiceDeploymentEntity;
import com.autotriage.domain.repository.ServiceDeploymentRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic SRE deployment correlation tool.
 * <p>
 * Queries the {@code service_deployment} table for releases within the preceding 2 hours
 * to verify or rule out BAD_DEPLOY_REGRESSION hypotheses.
 */
@Component
public class DeploymentTool {

    private static final Logger log = LoggerFactory.getLogger(DeploymentTool.class);
    private static final Duration RECENT_WINDOW = Duration.ofHours(2);

    private final ServiceDeploymentRepository deploymentRepository;

    public DeploymentTool(
            @Qualifier("domainServiceDeploymentRepository") ServiceDeploymentRepository deploymentRepository) {
        this.deploymentRepository = deploymentRepository;
    }

    @Tool(description = "Query service deployment registry to check if a new version or commit was deployed in the last 2 hours (e.g. for bad-deploy regression verification)")
    @Transactional(readOnly = true)
    public String getRecentDeployments(String serviceName) {
        log.info("Executing DeploymentTool getRecentDeployments for service={}", serviceName);

        Instant cutoff = Instant.now().minus(RECENT_WINDOW);
        List<ServiceDeploymentEntity> recentDeployments = deploymentRepository
                .findByServiceAndDeployedAtAfterOrderByDeployedAtDesc(serviceName, cutoff);

        if (!recentDeployments.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("Recent deployments within last 2 hours for ").append(serviceName).append(":\n");
            for (ServiceDeploymentEntity d : recentDeployments) {
                sb.append(String.format("- Version: %s | Deployed: %s | Commit: %s | Summary: %s\n",
                        d.getVersion(), d.getDeployedAt(), d.getGitCommitSha(), d.getChangeSummary()));
            }
            return sb.toString();
        }

        // Check latest baseline deployment for context
        List<ServiceDeploymentEntity> latest = deploymentRepository
                .findTop5ByServiceOrderByDeployedAtDesc(serviceName);

        if (!latest.isEmpty()) {
            ServiceDeploymentEntity baseline = latest.get(0);
            return String.format(
                    "No deployments within the last 2 hours for %s. Baseline version: %s (deployed at %s, commit %s: '%s')",
                    serviceName, baseline.getVersion(), baseline.getDeployedAt(),
                    baseline.getGitCommitSha(), baseline.getChangeSummary());
        }

        return "No deployment history found in registry for service: " + serviceName;
    }
}
