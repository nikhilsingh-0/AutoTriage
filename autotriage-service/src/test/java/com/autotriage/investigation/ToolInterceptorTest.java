package com.autotriage.investigation;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.InvestigationStepEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ToolInterceptorTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private InvestigationStepRepository investigationStepRepository;

    private ToolInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new ToolInterceptor(incidentRepository, investigationStepRepository);
    }

    @Test
    @DisplayName("Executes backend tool, increments step count, and persists investigation_step to DB")
    void executesAndPersistsStepUnderBudget() {
        IncidentEntity incident = new IncidentEntity(
                "AT-step-001", "fp-1", "payment-service", "critical",
                "INVESTIGATING", "DbPoolExhaustion", Instant.now());
        when(incidentRepository.findById("AT-step-001")).thenReturn(Optional.of(incident));

        String result = interceptor.execute(
                "AT-step-001",
                "getDatabaseMetrics",
                "{\"service\": \"payment-service\"}",
                () -> "{\"active\": 10, \"pending\": 18}"
        );

        assertEquals("{\"active\": 10, \"pending\": 18}", result);
        assertEquals(1, interceptor.getStepCount("AT-step-001"));
        assertFalse(interceptor.isBudgetExhausted("AT-step-001"));

        ArgumentCaptor<InvestigationStepEntity> captor = ArgumentCaptor.forClass(InvestigationStepEntity.class);
        verify(investigationStepRepository).save(captor.capture());

        InvestigationStepEntity step = captor.getValue();
        assertEquals(1, step.getStepNumber());
        assertEquals("getDatabaseMetrics", step.getToolName());
        assertEquals("{\"service\": \"payment-service\"}", step.getToolInput());
        assertEquals("{\"active\": 10, \"pending\": 18}", step.getToolOutput());
    }

    @Test
    @DisplayName("Enforces MAX_STEPS = 8 budget: stops calling backend tool and returns synthetic exhaustion message")
    void enforcesMaxStepsBudgetAndStopsBackendExecution() {
        IncidentEntity incident = new IncidentEntity(
                "AT-budget-001", "fp-1", "payment-service", "critical",
                "INVESTIGATING", "DbPoolExhaustion", Instant.now());
        when(incidentRepository.findById("AT-budget-001")).thenReturn(Optional.of(incident));

        // Execute 8 steps up to the budget limit
        for (int i = 1; i <= 8; i++) {
            final int step = i;
            String res = interceptor.execute(
                    "AT-budget-001",
                    "stepTool" + step,
                    "{}",
                    () -> "result-" + step
            );
            assertEquals("result-" + step, res);
        }

        assertEquals(8, interceptor.getStepCount("AT-budget-001"));
        assertTrue(interceptor.isBudgetExhausted("AT-budget-001"));

        // 9th call: MUST NOT call backend and MUST return synthetic message
        AtomicBoolean backendCalled = new AtomicBoolean(false);
        String exhaustedResult = interceptor.execute(
                "AT-budget-001",
                "excessTool",
                "{}",
                () -> {
                    backendCalled.set(true);
                    return "should not be called";
                }
        );

        assertFalse(backendCalled.get(), "Backend tool should NOT have been invoked after budget exhaustion");
        assertEquals(ToolInterceptor.BUDGET_EXHAUSTED_MESSAGE, exhaustedResult);
        // DB save should not have been called for 9th step
        verify(investigationStepRepository, times(8)).save(any());
    }

    @Test
    @DisplayName("Reset clears step counter for incident")
    void resetClearsStepCounter() {
        interceptor.execute("AT-reset", "tool1", "{}", () -> "ok");
        interceptor.execute("AT-reset", "tool2", "{}", () -> "ok");
        assertEquals(2, interceptor.getStepCount("AT-reset"));

        interceptor.reset("AT-reset");
        assertEquals(0, interceptor.getStepCount("AT-reset"));
    }
}
