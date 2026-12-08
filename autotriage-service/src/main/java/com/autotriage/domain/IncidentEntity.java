package com.autotriage.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "incident")
public class IncidentEntity {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "alert_fingerprint", nullable = false, length = 128)
    private String alertFingerprint;

    @Column(nullable = false, length = 64)
    private String service;

    @Column(nullable = false, length = 32)
    private String severity;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "alert_name", nullable = false, length = 128)
    private String alertName;

    @Column(name = "detected_at", nullable = false)
    private Instant detectedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "incident", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<IncidentEventEntity> events = new ArrayList<>();

    public IncidentEntity() {
    }

    public IncidentEntity(String id, String alertFingerprint, String service, String severity,
                          String status, String alertName, Instant detectedAt) {
        this.id = id;
        this.alertFingerprint = alertFingerprint;
        this.service = service;
        this.severity = severity;
        this.status = status;
        this.alertName = alertName;
        this.detectedAt = detectedAt != null ? detectedAt : Instant.now();
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    @PrePersist
    public void prePersist() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
        if (this.detectedAt == null) {
            this.detectedAt = now;
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = Instant.now();
    }

    public void addEvent(String eventType, String description) {
        IncidentEventEntity event = new IncidentEventEntity(this, eventType, description);
        this.events.add(event);
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getAlertFingerprint() {
        return alertFingerprint;
    }

    public void setAlertFingerprint(String alertFingerprint) {
        this.alertFingerprint = alertFingerprint;
    }

    public String getService() {
        return service;
    }

    public void setService(String service) {
        this.service = service;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAlertName() {
        return alertName;
    }

    public void setAlertName(String alertName) {
        this.alertName = alertName;
    }

    public String getTitle() {
        return alertName;
    }

    public void setTitle(String title) {
        this.alertName = title;
    }

    public Instant getDetectedAt() {
        return detectedAt;
    }

    public void setDetectedAt(Instant detectedAt) {
        this.detectedAt = detectedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<IncidentEventEntity> getEvents() {
        return events;
    }

    public void setEvents(List<IncidentEventEntity> events) {
        this.events = events != null ? events : new ArrayList<>();
    }
}
