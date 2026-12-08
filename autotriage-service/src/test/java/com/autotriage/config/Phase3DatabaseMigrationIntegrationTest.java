package com.autotriage.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "autotriage.ai.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class Phase3DatabaseMigrationIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            .withStartupTimeout(java.time.Duration.ofMinutes(2));

    @DynamicPropertySource
    static void properties(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void verifiesAllPhase3TablesExist() {
        List<String> expectedTables = List.of(
                "incident",
                "incident_event",
                "investigation_step",
                "service_deployment",
                "diagnosis",
                "knowledge_document",
                "incidents",
                "incident_events",
                "investigations",
                "diagnoses"
        );

        for (String table : expectedTables) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name = ?",
                    Integer.class,
                    table
            );
            assertThat(count)
                    .as("Table %s should exist in public schema", table)
                    .isEqualTo(1);
        }
    }

    @Test
    void verifiesSeededKnowledgeDocumentsAndDecoyPostmortem() {
        Integer totalDocs = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM knowledge_document",
                Integer.class
        );
        assertThat(totalDocs).isGreaterThanOrEqualTo(5);

        // Verify Decoy Postmortem #042
        List<Map<String, Object>> decoy = jdbcTemplate.queryForList(
                "SELECT * FROM knowledge_document WHERE doc_type = 'POSTMORTEM' AND title LIKE '%#042%'"
        );
        assertThat(decoy).hasSize(1);
        assertThat((String) decoy.get(0).get("title")).contains("Postmortem #042");

        // Verify Runbooks
        List<String> runbookTitles = jdbcTemplate.queryForList(
                "SELECT title FROM knowledge_document WHERE doc_type = 'RUNBOOK'",
                String.class
        );
        assertThat(runbookTitles).contains(
                "Runbook: HikariCP Database Connection Pool Exhaustion",
                "Runbook: Bad Deployment Code Regression",
                "Runbook: Downstream Dependency Latency and Timeout",
                "Runbook: Payment Gateway Authentication Failure"
        );
    }

    @Test
    void verifiesBaselineServiceDeployments() {
        List<Map<String, Object>> deployments = jdbcTemplate.queryForList(
                "SELECT service, version, git_commit_sha FROM service_deployment ORDER BY deployed_at ASC"
        );
        assertThat(deployments).isNotEmpty();
        assertThat(deployments).extracting(row -> row.get("service"))
                .contains("payment-service", "order-service");
        assertThat(deployments).extracting(row -> row.get("version"))
                .contains("v2.0.4", "v1.2.0");
    }
}
