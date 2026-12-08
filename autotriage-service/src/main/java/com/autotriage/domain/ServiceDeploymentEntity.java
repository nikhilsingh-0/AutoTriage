package com.autotriage.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "service_deployment")
public class ServiceDeploymentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String service;

    @Column(nullable = false, length = 32)
    private String version;

    @Column(name = "deployed_at", nullable = false)
    private Instant deployedAt;

    @Column(name = "git_commit_sha", nullable = false, length = 40)
    private String gitCommitSha;

    @Column(name = "change_summary", nullable = false, columnDefinition = "TEXT")
    private String changeSummary;

    public ServiceDeploymentEntity() {
    }

    public ServiceDeploymentEntity(String service, String version, Instant deployedAt,
                                   String gitCommitSha, String changeSummary) {
        this.service = service;
        this.version = version;
        this.deployedAt = deployedAt != null ? deployedAt : Instant.now();
        this.gitCommitSha = gitCommitSha;
        this.changeSummary = changeSummary;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getService() {
        return service;
    }

    public void setService(String service) {
        this.service = service;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Instant getDeployedAt() {
        return deployedAt;
    }

    public void setDeployedAt(Instant deployedAt) {
        this.deployedAt = deployedAt;
    }

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public void setChangeSummary(String changeSummary) {
        this.changeSummary = changeSummary;
    }
}
