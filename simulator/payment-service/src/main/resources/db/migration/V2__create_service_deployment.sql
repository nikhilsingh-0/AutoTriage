CREATE TABLE IF NOT EXISTS service_deployment (
    id BIGSERIAL PRIMARY KEY,
    service VARCHAR(64) NOT NULL,
    version VARCHAR(32) NOT NULL,
    deployed_at TIMESTAMPTZ NOT NULL,
    git_commit_sha VARCHAR(40) NOT NULL,
    change_summary TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_deployment_service_time ON service_deployment (service, deployed_at DESC);

INSERT INTO service_deployment (service, version, deployed_at, git_commit_sha, change_summary)
VALUES ('payment-service', 'v2.0.4', NOW() - INTERVAL '24 HOURS', 'f8e7d6c', 'Stable release of payment processing engine');
