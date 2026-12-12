package com.autotriage.investigation;

import com.autotriage.investigation.ConfidenceCalculator.ConfidenceResult;
import com.autotriage.investigation.model.Hypothesis;
import com.autotriage.investigation.model.StructuredDiagnosis;
import com.autotriage.investigation.tool.DbPoolTool;
import com.autotriage.investigation.tool.KnowledgeBaseTool;
import com.autotriage.investigation.tool.LogsTool;
import com.autotriage.investigation.tool.MetricsTool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Spring AI ChatClient runner and orchestrator for autonomous incident investigations
 * (Architecture Section 8, 9, 10, 11, 13).
 */
@Component
public class AgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestrator.class);

    private static final String SRE_INVESTIGATION_SYSTEM_PROMPT = """
            You are an expert SRE incident investigation agent for a distributed microservices platform.
            Your task is to investigate a production alert autonomously using read-only telemetry and knowledge base tools.

            MANDATORY INVESTIGATION WORKFLOW:
            1. Query getServiceMetrics(serviceName) to examine 5xx error rate, p95 latency, CPU utilization, and JVM heap.
            2. Query searchLogs(serviceName) (and searchLogsByTraceId(traceId) for cross-service traces) to examine error traces and exceptions.
            3. Query getDatabaseMetrics(serviceName) if pool saturation or database latency is suspected.
            4. Query searchKnowledgeBase(query) to find runbooks and historical postmortems (including Decoy Postmortem #042).

            DECOY VERIFICATION:
            - When knowledge base returns historical postmortems (e.g. Decoy Postmortem #042 CPU Throttling), verify against live telemetry.
            - If live metrics do not corroborate the postmortem (e.g. CPU is healthy at 34%), explicitly mark the hypothesis as REJECTED with evidence.

            You MUST formulate structured hypotheses:
            - Each hypothesis must declare: hypothesis title, status ("SUPPORTED" or "REJECTED"), and empirical evidence.
            - Populate supportingEvidence with verified telemetry signals.
            - Populate contradictingEvidence with telemetry ruling out decoys or alternative causes.
            - Populate recommendedActions with prioritized mitigation steps.
            - DO NOT formulate confidence; confidence is deterministically calculated by the runtime engine.
            """;

    private final ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;
    private final MetricsTool metricsTool;
    private final DbPoolTool dbPoolTool;
    private final LogsTool logsTool;
    private final KnowledgeBaseTool knowledgeBaseTool;
    private final ToolInterceptor toolInterceptor;
    private final ConfidenceCalculator confidenceCalculator;
    private final boolean aiEnabled;

    public AgentOrchestrator(
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            MetricsTool metricsTool,
            DbPoolTool dbPoolTool,
            LogsTool logsTool,
            KnowledgeBaseTool knowledgeBaseTool,
            ToolInterceptor toolInterceptor,
            ConfidenceCalculator confidenceCalculator,
            @Value("${autotriage.ai.enabled:true}") boolean aiEnabled) {
        this.chatClientBuilderProvider = chatClientBuilderProvider;
        this.metricsTool = metricsTool;
        this.dbPoolTool = dbPoolTool;
        this.logsTool = logsTool;
        this.knowledgeBaseTool = knowledgeBaseTool;
        this.toolInterceptor = toolInterceptor;
        this.confidenceCalculator = confidenceCalculator;
        this.aiEnabled = aiEnabled;
    }

    public StructuredDiagnosis investigate(String incidentId, String serviceName, String title, String severity) {
        return investigate(incidentId, serviceName, title, severity, true);
    }

    public StructuredDiagnosis investigate(String incidentId, String serviceName, String title, String severity,
                                           boolean enableRag) {

        log.info("event=agent_investigation_started incidentId={} service={} title='{}' severity={} rag={}",
                incidentId, serviceName, title, severity, enableRag);

        toolInterceptor.reset(incidentId);

        ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
        if (!aiEnabled || builder == null) {
            String reason = !aiEnabled ? "AI investigation is disabled" : "ChatClient.Builder bean is unavailable";
            log.warn("event=ai_unavailable incidentId={} service={} reason='{}'",
                    incidentId, serviceName, reason);
            return inconclusiveDiagnosis(incidentId, serviceName, reason);
        }

        try {
            StructuredDiagnosis diagnosis = runAiInvestigation(builder, incidentId, serviceName, title, severity, enableRag);
            log.info("event=agent_investigation_completed incidentId={} service={} confidence={} stepsUsed={}/{} budgetExhausted={}",
                    incidentId, serviceName, diagnosis.confidence(),
                    toolInterceptor.getStepCount(incidentId), ToolInterceptor.MAX_STEPS,
                    toolInterceptor.isBudgetExhausted(incidentId));
            return diagnosis;
        } catch (Exception e) {
            log.error("event=llm_investigation_failed incidentId={} service={} stepsUsed={}/{} reason='{}'",
                    incidentId, serviceName, toolInterceptor.getStepCount(incidentId),
                    ToolInterceptor.MAX_STEPS, e.getMessage(), e);
            return inconclusiveDiagnosis(incidentId, serviceName, "LLM investigation failed: " + e.getMessage());
        }
    }

    private StructuredDiagnosis runAiInvestigation(ChatClient.Builder builder, String incidentId,
                                                   String serviceName, String title, String severity,
                                                   boolean enableRag) {
        List<ToolCallback> rawCallbacksList = new ArrayList<>();
        Collections.addAll(rawCallbacksList, ToolCallbacks.from(metricsTool));
        Collections.addAll(rawCallbacksList, ToolCallbacks.from(dbPoolTool));
        Collections.addAll(rawCallbacksList, ToolCallbacks.from(logsTool));
        if (enableRag) {
            Collections.addAll(rawCallbacksList, ToolCallbacks.from(knowledgeBaseTool));
        }

        List<ToolCallback> interceptedTools = toolInterceptor.wrapAll(
                incidentId, rawCallbacksList.toArray(new ToolCallback[0])
        );

        ChatClient chatClient = builder
                .defaultSystem(SRE_INVESTIGATION_SYSTEM_PROMPT)
                .build();

        String userPrompt = String.format("""
                Investigate production incident:
                - Incident ID: %s
                - Affected Service: %s
                - Title: %s
                - Severity: %s

                Invoke telemetry, database, and knowledge base tools to identify the verified root cause.
                Formulate structured hypotheses (evaluating potential decoys) and return empirical evidence.
                """, incidentId, serviceName, title, severity);

        RawAgentDiagnosis raw = chatClient.prompt()
                .user(userPrompt)
                .tools((Object[]) interceptedTools.toArray(new ToolCallback[0]))
                .call()
                .entity(RawAgentDiagnosis.class);

        if (raw == null || raw.probableRootCause() == null || raw.probableRootCause().isBlank()) {
            throw new IllegalStateException("LLM returned empty diagnosis payload");
        }

        boolean budgetExhausted = toolInterceptor.isBudgetExhausted(incidentId);
        ConfidenceResult confidenceResult = confidenceCalculator.calculate(
                raw.hypotheses(),
                raw.supportingEvidence(),
                raw.contradictingEvidence(),
                budgetExhausted
        );

        return new StructuredDiagnosis(
                incidentId,
                serviceName,
                raw.probableRootCause(),
                confidenceResult.confidence(),
                confidenceResult.reasoning(),
                raw.summary(),
                raw.hypotheses(),
                raw.supportingEvidence(),
                raw.contradictingEvidence(),
                raw.recommendedActions()
        );
    }

    private StructuredDiagnosis inconclusiveDiagnosis(String incidentId, String serviceName, String reason) {
        return new StructuredDiagnosis(
                incidentId,
                serviceName,
                "Investigation inconclusive: " + reason,
                ConfidenceCalculator.INCONCLUSIVE,
                reason,
                "Automated AI investigation could not complete (" + reason + "). Manual SRE review required.",
                List.of(),
                List.of(),
                List.of(),
                List.of("Verify LLM provider configuration and inspect telemetry/logs manually for " + serviceName)
        );
    }

    public record RawAgentDiagnosis(
            String probableRootCause,
            String summary,
            List<Hypothesis> hypotheses,
            List<String> supportingEvidence,
            List<String> contradictingEvidence,
            List<String> recommendedActions
    ) {}
}
