-- Enable vector extension
CREATE EXTENSION IF NOT EXISTS vector;

-- ============================================================================
-- Authoritative Incident Table (V2 Architecture Specification)
-- ============================================================================
CREATE TABLE incident (
    id VARCHAR(64) PRIMARY KEY,
    alert_fingerprint VARCHAR(128) NOT NULL,
    service VARCHAR(64) NOT NULL,
    severity VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    alert_name VARCHAR(128) NOT NULL,
    detected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_incident_status_fingerprint ON incident (alert_fingerprint, status);
CREATE INDEX idx_incident_service ON incident (service);
CREATE INDEX idx_incident_detected_at ON incident (detected_at DESC);

-- ============================================================================
-- Incident Event Audit Timeline
-- ============================================================================
CREATE TABLE incident_event (
    id BIGSERIAL PRIMARY KEY,
    incident_id VARCHAR(64) NOT NULL REFERENCES incident(id) ON DELETE CASCADE,
    event_type VARCHAR(64) NOT NULL,
    description TEXT NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_incident_event_incident_id ON incident_event (incident_id);
CREATE INDEX idx_incident_event_occurred_at ON incident_event (occurred_at DESC);

-- ============================================================================
-- Investigation Step Audit Trail (Every tool invocation recorded)
-- ============================================================================
CREATE TABLE investigation_step (
    id BIGSERIAL PRIMARY KEY,
    incident_id VARCHAR(64) NOT NULL REFERENCES incident(id) ON DELETE CASCADE,
    step_number INT NOT NULL,
    tool_name VARCHAR(64) NOT NULL,
    tool_input JSONB NOT NULL,
    tool_output JSONB NOT NULL,
    executed_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_investigation_step_incident_id ON investigation_step (incident_id);

-- ============================================================================
-- Service Deployment Registry (For Bad-Deploy Correlation)
-- ============================================================================
CREATE TABLE service_deployment (
    id BIGSERIAL PRIMARY KEY,
    service VARCHAR(64) NOT NULL,
    version VARCHAR(32) NOT NULL,
    deployed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    git_commit_sha VARCHAR(40) NOT NULL,
    change_summary TEXT NOT NULL
);

CREATE INDEX idx_deployment_service_time ON service_deployment (service, deployed_at DESC);

-- ============================================================================
-- Structured Diagnosis with Explicit Hypotheses & Evidence Arrays
-- ============================================================================
CREATE TABLE diagnosis (
    id BIGSERIAL PRIMARY KEY,
    incident_id VARCHAR(64) NOT NULL UNIQUE REFERENCES incident(id) ON DELETE CASCADE,
    root_cause TEXT NOT NULL,
    confidence VARCHAR(32) NOT NULL,
    confidence_reasoning TEXT NOT NULL,
    summary TEXT NOT NULL,
    hypotheses JSONB NOT NULL,
    supporting_evidence JSONB NOT NULL,
    contradicting_evidence JSONB NOT NULL,
    recommended_actions JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_diagnosis_incident_id ON diagnosis (incident_id);

-- ============================================================================
-- Knowledge Base Documents & Embeddings
-- ============================================================================
CREATE TABLE knowledge_document (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    doc_type VARCHAR(64) NOT NULL,
    content TEXT NOT NULL,
    metadata JSONB,
    embedding vector(1536)
);

CREATE INDEX idx_knowledge_embedding ON knowledge_document 
USING hnsw (embedding vector_cosine_ops);

-- ============================================================================
-- Compatibility Tables for existing JPA entities (incidents, incident_events, investigations, diagnoses)
-- ============================================================================
CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    service_name VARCHAR(120) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    detected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL
);

CREATE INDEX idx_incidents_service_name ON incidents(service_name);
CREATE INDEX idx_incidents_status ON incidents(status);
CREATE INDEX idx_incidents_detected_at ON incidents(detected_at DESC);

CREATE TABLE incident_events (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    event_type VARCHAR(50) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    metadata JSONB
);

CREATE INDEX idx_incident_events_incident_id ON incident_events(incident_id);
CREATE INDEX idx_incident_events_occurred_at ON incident_events(occurred_at DESC);

CREATE TABLE investigations (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE,
    summary VARCHAR(1000),
    error_message VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_investigations_incident_id ON investigations(incident_id);
CREATE INDEX idx_investigations_status ON investigations(status);

CREATE TABLE diagnoses (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    investigation_id UUID REFERENCES investigations(id) ON DELETE CASCADE,
    probable_root_cause VARCHAR(255) NOT NULL,
    confidence VARCHAR(30) NOT NULL,
    summary TEXT NOT NULL,
    supporting_evidence JSONB,
    contradicting_evidence JSONB,
    recommended_actions JSONB,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_diagnoses_incident_id ON diagnoses(incident_id);
CREATE INDEX idx_diagnoses_investigation_id ON diagnoses(investigation_id);
