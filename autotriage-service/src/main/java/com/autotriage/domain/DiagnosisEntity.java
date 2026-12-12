package com.autotriage.domain;

import com.autotriage.investigation.model.Hypothesis;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Entity
@Table(name = "diagnosis")
public class DiagnosisEntity {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisEntity.class);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .findAndRegisterModules()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, unique = true)
    private IncidentEntity incident;

    @Column(name = "root_cause", nullable = false, columnDefinition = "TEXT")
    private String rootCause;

    @Column(name = "confidence", nullable = false, length = 32)
    private String confidence;

    @Column(name = "confidence_reasoning", nullable = false, columnDefinition = "TEXT")
    private String confidenceReasoning;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "hypotheses", nullable = false, columnDefinition = "jsonb")
    private List<Hypothesis> hypotheses = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "supporting_evidence", nullable = false, columnDefinition = "jsonb")
    private List<String> supportingEvidence = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "contradicting_evidence", nullable = false, columnDefinition = "jsonb")
    private List<String> contradictingEvidence = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recommended_actions", nullable = false, columnDefinition = "jsonb")
    private List<String> recommendedActions = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public DiagnosisEntity() {
    }

    public DiagnosisEntity(IncidentEntity incident, String rootCause, String confidence,
                           String confidenceReasoning, String summary) {
        this.incident = incident;
        this.rootCause = rootCause;
        this.confidence = confidence;
        this.confidenceReasoning = confidenceReasoning;
        this.summary = summary;
        this.createdAt = Instant.now();
    }

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.hypotheses == null) {
            this.hypotheses = new ArrayList<>();
        }
        if (this.supportingEvidence == null) {
            this.supportingEvidence = new ArrayList<>();
        }
        if (this.contradictingEvidence == null) {
            this.contradictingEvidence = new ArrayList<>();
        }
        if (this.recommendedActions == null) {
            this.recommendedActions = new ArrayList<>();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public IncidentEntity getIncident() {
        return incident;
    }

    public void setIncident(IncidentEntity incident) {
        this.incident = incident;
    }

    public String getRootCause() {
        return rootCause;
    }

    public void setRootCause(String rootCause) {
        this.rootCause = rootCause;
    }

    public String getConfidence() {
        return confidence;
    }

    public void setConfidence(String confidence) {
        this.confidence = confidence;
    }

    public String getConfidenceReasoning() {
        return confidenceReasoning;
    }

    public void setConfidenceReasoning(String confidenceReasoning) {
        this.confidenceReasoning = confidenceReasoning;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getHypotheses() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this.hypotheses != null ? this.hypotheses : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize hypotheses: {}", e.getMessage());
            return "[]";
        }
    }

    public void setHypotheses(String hypotheses) {
        if (hypotheses == null || hypotheses.isBlank()) {
            this.hypotheses = new ArrayList<>();
            return;
        }
        try {
            this.hypotheses = OBJECT_MAPPER.readValue(hypotheses, new TypeReference<List<Hypothesis>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize hypotheses: {}", e.getMessage());
            this.hypotheses = new ArrayList<>();
        }
    }

    public List<Hypothesis> getHypothesesList() {
        return this.hypotheses != null ? this.hypotheses : new ArrayList<>();
    }

    public void setHypothesesList(List<Hypothesis> hypothesesList) {
        this.hypotheses = hypothesesList != null ? new ArrayList<>(hypothesesList) : new ArrayList<>();
    }

    public String getSupportingEvidence() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this.supportingEvidence != null ? this.supportingEvidence : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize supportingEvidence: {}", e.getMessage());
            return "[]";
        }
    }

    public void setSupportingEvidence(String supportingEvidence) {
        if (supportingEvidence == null || supportingEvidence.isBlank()) {
            this.supportingEvidence = new ArrayList<>();
            return;
        }
        try {
            this.supportingEvidence = OBJECT_MAPPER.readValue(supportingEvidence, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize supportingEvidence: {}", e.getMessage());
            this.supportingEvidence = new ArrayList<>();
        }
    }

    public List<String> getSupportingEvidenceList() {
        return this.supportingEvidence != null ? this.supportingEvidence : new ArrayList<>();
    }

    public void setSupportingEvidenceList(List<String> evidence) {
        this.supportingEvidence = evidence != null ? new ArrayList<>(evidence) : new ArrayList<>();
    }

    public String getContradictingEvidence() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this.contradictingEvidence != null ? this.contradictingEvidence : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize contradictingEvidence: {}", e.getMessage());
            return "[]";
        }
    }

    public void setContradictingEvidence(String contradictingEvidence) {
        if (contradictingEvidence == null || contradictingEvidence.isBlank()) {
            this.contradictingEvidence = new ArrayList<>();
            return;
        }
        try {
            this.contradictingEvidence = OBJECT_MAPPER.readValue(contradictingEvidence, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize contradictingEvidence: {}", e.getMessage());
            this.contradictingEvidence = new ArrayList<>();
        }
    }

    public List<String> getContradictingEvidenceList() {
        return this.contradictingEvidence != null ? this.contradictingEvidence : new ArrayList<>();
    }

    public void setContradictingEvidenceList(List<String> evidence) {
        this.contradictingEvidence = evidence != null ? new ArrayList<>(evidence) : new ArrayList<>();
    }

    public String getRecommendedActions() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this.recommendedActions != null ? this.recommendedActions : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize recommendedActions: {}", e.getMessage());
            return "[]";
        }
    }

    public void setRecommendedActions(String recommendedActions) {
        if (recommendedActions == null || recommendedActions.isBlank()) {
            this.recommendedActions = new ArrayList<>();
            return;
        }
        try {
            this.recommendedActions = OBJECT_MAPPER.readValue(recommendedActions, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize recommendedActions: {}", e.getMessage());
            this.recommendedActions = new ArrayList<>();
        }
    }

    public List<String> getRecommendedActionsList() {
        return this.recommendedActions != null ? this.recommendedActions : new ArrayList<>();
    }

    public void setRecommendedActionsList(List<String> actions) {
        this.recommendedActions = actions != null ? new ArrayList<>(actions) : new ArrayList<>();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
