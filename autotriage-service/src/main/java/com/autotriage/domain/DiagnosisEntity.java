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

    @Column(name = "hypotheses", nullable = false, columnDefinition = "TEXT")
    private String hypotheses = "[]";

    @Column(name = "supporting_evidence", nullable = false, columnDefinition = "TEXT")
    private String supportingEvidence = "[]";

    @Column(name = "contradicting_evidence", nullable = false, columnDefinition = "TEXT")
    private String contradictingEvidence = "[]";

    @Column(name = "recommended_actions", nullable = false, columnDefinition = "TEXT")
    private String recommendedActions = "[]";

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
        return hypotheses;
    }

    public void setHypotheses(String hypotheses) {
        this.hypotheses = hypotheses != null ? hypotheses : "[]";
    }

    public List<Hypothesis> getHypothesesList() {
        try {
            return OBJECT_MAPPER.readValue(this.hypotheses, new TypeReference<List<Hypothesis>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize hypotheses: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    public void setHypothesesList(List<Hypothesis> hypothesesList) {
        try {
            this.hypotheses = OBJECT_MAPPER.writeValueAsString(hypothesesList != null ? hypothesesList : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize hypotheses: {}", e.getMessage());
            this.hypotheses = "[]";
        }
    }

    public String getSupportingEvidence() {
        return supportingEvidence;
    }

    public void setSupportingEvidence(String supportingEvidence) {
        this.supportingEvidence = supportingEvidence != null ? supportingEvidence : "[]";
    }

    public List<String> getSupportingEvidenceList() {
        try {
            return OBJECT_MAPPER.readValue(this.supportingEvidence, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize supportingEvidence: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    public void setSupportingEvidenceList(List<String> evidence) {
        try {
            this.supportingEvidence = OBJECT_MAPPER.writeValueAsString(evidence != null ? evidence : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize supportingEvidence: {}", e.getMessage());
            this.supportingEvidence = "[]";
        }
    }

    public String getContradictingEvidence() {
        return contradictingEvidence;
    }

    public void setContradictingEvidence(String contradictingEvidence) {
        this.contradictingEvidence = contradictingEvidence != null ? contradictingEvidence : "[]";
    }

    public List<String> getContradictingEvidenceList() {
        try {
            return OBJECT_MAPPER.readValue(this.contradictingEvidence, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize contradictingEvidence: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    public void setContradictingEvidenceList(List<String> evidence) {
        try {
            this.contradictingEvidence = OBJECT_MAPPER.writeValueAsString(evidence != null ? evidence : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize contradictingEvidence: {}", e.getMessage());
            this.contradictingEvidence = "[]";
        }
    }

    public String getRecommendedActions() {
        return recommendedActions;
    }

    public void setRecommendedActions(String recommendedActions) {
        this.recommendedActions = recommendedActions != null ? recommendedActions : "[]";
    }

    public List<String> getRecommendedActionsList() {
        try {
            return OBJECT_MAPPER.readValue(this.recommendedActions, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.error("Failed to deserialize recommendedActions: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    public void setRecommendedActionsList(List<String> actions) {
        try {
            this.recommendedActions = OBJECT_MAPPER.writeValueAsString(actions != null ? actions : List.of());
        } catch (Exception e) {
            log.error("Failed to serialize recommendedActions: {}", e.getMessage());
            this.recommendedActions = "[]";
        }
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
