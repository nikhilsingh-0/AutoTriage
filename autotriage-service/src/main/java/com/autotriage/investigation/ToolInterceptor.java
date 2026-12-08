package com.autotriage.investigation;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.InvestigationStepEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Tool Interceptor bounding Spring AI's tool-calling loop at MAX_STEPS = 8
 * and persisting each tool invocation to investigation_step table (Architecture Section 8).
 */
@Component
public class ToolInterceptor {

    private static final Logger log = LoggerFactory.getLogger(ToolInterceptor.class);

    public static final int MAX_STEPS = 8;
    public static final String BUDGET_EXHAUSTED_MESSAGE =
            "TOOL BUDGET EXHAUSTED (8/8). Synthesize final diagnosis NOW using existing evidence.";

    private final IncidentRepository incidentRepository;
    private final InvestigationStepRepository investigationStepRepository;
    private final Map<String, AtomicInteger> stepCounters = new ConcurrentHashMap<>();

    public ToolInterceptor(
            @Qualifier("domainIncidentRepository") IncidentRepository incidentRepository,
            @Qualifier("domainInvestigationStepRepository") InvestigationStepRepository investigationStepRepository) {
        this.incidentRepository = incidentRepository;
        this.investigationStepRepository = investigationStepRepository;
    }

    /**
     * Intercepts tool execution to check budget and record the audit step.
     */
    public String execute(String incidentId, String toolName, String toolInput, Supplier<String> backendCall) {
        String safeIncidentId = (incidentId != null && !incidentId.isBlank()) ? incidentId : "unknown-incident";
        AtomicInteger counter = stepCounters.computeIfAbsent(safeIncidentId, k -> new AtomicInteger(0));

        int currentCount = counter.get();

        // 1. Check Step Budget: step_count >= MAX_STEPS (8)?
        if (currentCount >= MAX_STEPS) {
            log.warn("event=tool_budget_exhausted incidentId={} stepCount={} maxSteps={} toolName={}",
                    safeIncidentId, currentCount, MAX_STEPS, toolName);
            return BUDGET_EXHAUSTED_MESSAGE;
        }

        // 2. Increment step count
        int stepNumber = counter.incrementAndGet();
        log.info("event=tool_execution_intercepted incidentId={} stepNumber={}/{} toolName={}",
                safeIncidentId, stepNumber, MAX_STEPS, toolName);

        // 3. Execute Backend Tool
        String toolOutput;
        try {
            toolOutput = backendCall.get();
            if (toolOutput == null) {
                toolOutput = "{}";
            }
        } catch (Exception e) {
            log.error("event=tool_execution_failed incidentId={} toolName={} error={}",
                    safeIncidentId, toolName, e.getMessage(), e);
            toolOutput = "{\"error\": \"" + e.getMessage() + "\"}";
        }

        // 4. Persist step to DB (investigation_step table)
        persistStep(safeIncidentId, stepNumber, toolName, toolInput, toolOutput);

        return toolOutput;
    }

    private void persistStep(String incidentId, int stepNumber, String toolName, String toolInput, String toolOutput) {
        try {
            Optional<IncidentEntity> optIncident = incidentRepository.findById(incidentId);
            if (optIncident.isPresent()) {
                String safeInput = (toolInput != null && !toolInput.isBlank()) ? toolInput : "{}";
                String safeOutput = (toolOutput != null && !toolOutput.isBlank()) ? toolOutput : "{}";

                InvestigationStepEntity step = new InvestigationStepEntity(
                        optIncident.get(),
                        stepNumber,
                        toolName,
                        safeInput,
                        safeOutput
                );
                investigationStepRepository.save(step);
                log.debug("event=investigation_step_persisted incidentId={} stepNumber={} toolName={}",
                        incidentId, stepNumber, toolName);
            } else {
                log.warn("event=investigation_step_skip_persist incidentId={} not found in database", incidentId);
            }
        } catch (Exception e) {
            log.warn("event=investigation_step_persist_error incidentId={} stepNumber={} toolName={} error={}",
                    incidentId, stepNumber, toolName, e.getMessage());
        }
    }

    public int getStepCount(String incidentId) {
        if (incidentId == null) return 0;
        AtomicInteger counter = stepCounters.get(incidentId);
        return counter != null ? counter.get() : 0;
    }

    public boolean isBudgetExhausted(String incidentId) {
        return getStepCount(incidentId) >= MAX_STEPS;
    }

    public void reset(String incidentId) {
        if (incidentId != null) {
            stepCounters.remove(incidentId);
        }
    }

    public InvestigationToolCallback wrap(String incidentId, ToolCallback delegate) {
        return new InvestigationToolCallback(incidentId, delegate, this);
    }

    public List<ToolCallback> wrapAll(String incidentId, ToolCallback... delegates) {
        return wrapAll(incidentId, Arrays.asList(delegates));
    }

    public List<ToolCallback> wrapAll(String incidentId, List<ToolCallback> delegates) {
        List<ToolCallback> wrapped = new ArrayList<>(delegates.size());
        for (ToolCallback delegate : delegates) {
            wrapped.add(new InvestigationToolCallback(incidentId, delegate, this));
        }
        return wrapped;
    }
}
