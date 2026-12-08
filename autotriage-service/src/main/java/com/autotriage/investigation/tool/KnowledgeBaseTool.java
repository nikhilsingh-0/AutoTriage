package com.autotriage.investigation.tool;

import com.autotriage.domain.KnowledgeDocumentEntity;
import com.autotriage.domain.repository.KnowledgeDocumentRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic SRE knowledge base search tool.
 * <p>
 * Per Section 8 & 10:
 * Queries PostgreSQL {@code knowledge_document} table for relevant runbooks and
 * historical postmortems (including Decoy Postmortem #042) to provide
 * ground-truth diagnostic signatures for hypothesis verification.
 */
@Component
public class KnowledgeBaseTool {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseTool.class);

    private final KnowledgeDocumentRepository knowledgeRepository;

    public KnowledgeBaseTool(
            @Qualifier("domainKnowledgeDocumentRepository") KnowledgeDocumentRepository knowledgeRepository) {
        this.knowledgeRepository = knowledgeRepository;
    }

    @Tool(description = "Search engineering runbooks and historical postmortems in the knowledge base by symptom keywords (e.g. pool exhaustion, latency, timeout, CPU, 500)")
    @Transactional(readOnly = true)
    public String searchKnowledgeBase(String query) {
        log.info("Executing KnowledgeBaseTool searchKnowledgeBase for query='{}'", query);

        try {
            List<KnowledgeDocumentEntity> docs = knowledgeRepository.searchByKeyword(query);

            if (docs.isEmpty()) {
                // Broaden search to all runbooks/postmortems if query was too narrow
                docs = knowledgeRepository.findAll();
            }

            if (!docs.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                sb.append("Found ").append(Math.min(docs.size(), 3)).append(" relevant knowledge document(s):\n\n");
                int count = 0;
                for (KnowledgeDocumentEntity doc : docs) {
                    sb.append("### [").append(doc.getDocType()).append("] ").append(doc.getTitle()).append("\n");
                    sb.append(doc.getContent()).append("\n\n");
                    count++;
                    if (count >= 3) {
                        break;
                    }
                }
                return sb.toString();
            }
        } catch (Exception e) {
            log.warn("Knowledge repository query failed ({}). Serving baseline runbook.", e.getMessage());
        }

        return getFallbackKnowledge(query);
    }

    private String getFallbackKnowledge(String query) {
        String lower = query != null ? query.toLowerCase() : "";
        if (lower.contains("pool") || lower.contains("connection") || lower.contains("hikaricp")) {
            return """
                    ### [RUNBOOK] Runbook: HikariCP Database Connection Pool Exhaustion
                    **Symptoms:** HTTP 500 errors on endpoints performing database transactions.
                    **Telemetry Signature:**
                    - Prometheus `hikaricp_connections_active` reaches `hikaricp_connections_max` (10/10).
                    - `hikaricp_connections_pending` > 0.
                    - Host CPU and JVM heap memory remain within normal baseline ranges (<50%).
                    **Remediation:** Terminate hanging database transactions or expand connection pool.
                    """;
        }
        return """
                ### [RUNBOOK] Runbook: Generic Microservice Degradation
                **Symptoms:** Elevated error rate or latency.
                **Telemetry Signature:** Check service metrics, logs, and database pool saturation.
                """;
    }
}
