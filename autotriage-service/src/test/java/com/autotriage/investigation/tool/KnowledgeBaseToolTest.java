package com.autotriage.investigation.tool;

import com.autotriage.domain.KnowledgeDocumentEntity;
import com.autotriage.domain.repository.KnowledgeDocumentRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KnowledgeBaseToolTest {

    @Mock
    private KnowledgeDocumentRepository knowledgeRepository;

    private KnowledgeBaseTool knowledgeBaseTool;

    @BeforeEach
    void setUp() {
        knowledgeBaseTool = new KnowledgeBaseTool(knowledgeRepository);
    }

    @Test
    @DisplayName("Returns matching runbooks and decoy postmortem when querying for pool exhaustion")
    void returnsMatchingRunbookAndDecoy() {
        KnowledgeDocumentEntity runbook = new KnowledgeDocumentEntity(
                "Runbook: HikariCP Database Connection Pool Exhaustion",
                "RUNBOOK",
                "Applies to payment-service. active=10/10, pending > 0.",
                "{\"tags\": [\"database\", \"hikaricp\"]}"
        );
        KnowledgeDocumentEntity decoy = new KnowledgeDocumentEntity(
                "Postmortem #042 - Payment Service CPU Throttling Outage",
                "POSTMORTEM",
                "Affected service: payment-service. CPU sustained >90%. If CPU <50%, NOT applicable.",
                "{\"tags\": [\"cpu\", \"decoy\"]}"
        );

        when(knowledgeRepository.searchByKeyword("pool exhaustion"))
                .thenReturn(List.of(runbook, decoy));

        String result = knowledgeBaseTool.searchKnowledgeBase("pool exhaustion");

        assertNotNull(result);
        assertTrue(result.contains("Runbook: HikariCP Database Connection Pool Exhaustion"));
        assertTrue(result.contains("Postmortem #042"));
        assertTrue(result.contains("If CPU <50%, NOT applicable"));
    }

    @Test
    @DisplayName("Falls back to built-in runbook when repository throws exception")
    void fallsBackToBuiltinWhenRepositoryFails() {
        when(knowledgeRepository.searchByKeyword(anyString()))
                .thenThrow(new RuntimeException("Database offline"));

        String result = knowledgeBaseTool.searchKnowledgeBase("database connection pool");

        assertNotNull(result);
        assertTrue(result.contains("Runbook: HikariCP Database Connection Pool Exhaustion"));
    }
}
