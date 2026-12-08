package com.autotriage.investigation.tool;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LogsToolTest {

    @Mock
    private TelemetrySimulationService simulationService;

    private LogsTool logsTool;

    @BeforeEach
    void setUp() {
        logsTool = new LogsTool("http://localhost:59999", simulationService);
    }

    @Test
    @DisplayName("Collapses repetitive internal stack frames into a single collapsed marker")
    void collapsesRepetitiveStackFrames() {
        String rawLogs = """
                2026-10-30T12:00:00.000Z ERROR [payment-service] org.postgresql.util.PSQLException: Connection is not available
                    at org.springframework.orm.jpa.ExtendedEntityManagerCreator.invoke(ExtendedEntityManagerCreator.java:362)
                    at org.springframework.transaction.interceptor.TransactionInterceptor.invoke(TransactionInterceptor.java:119)
                    at java.base/java.lang.reflect.Method.invoke(Method.java:580)
                    at org.apache.tomcat.util.threads.TaskThread.run(TaskThread.java:61)
                2026-10-30T12:00:01.000Z ERROR [payment-service] SQLTransientConnectionException: Connection acquisition timeout
                """;

        String sanitized = logsTool.sanitizeAndCapLogPayload(rawLogs);

        assertTrue(sanitized.contains("PSQLException"));
        assertTrue(sanitized.contains("[... internal runtime stack frames collapsed ...]"));
        assertTrue(sanitized.contains("SQLTransientConnectionException"));
        // Framework stack lines should be collapsed
        assertFalse(sanitized.contains("ExtendedEntityManagerCreator.java"));
    }

    @Test
    @DisplayName("Enforces mandatory 1,200 character cap for token protection")
    void enforces1200CharacterCap() {
        StringBuilder bigLog = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            bigLog.append("2026-10-30T12:00:00.").append(i).append("Z ERROR [payment-service] Unique error event line number ").append(i)
                  .append(" with additional verbose telemetry details and diagnostic metadata\n");
        }

        String sanitized = logsTool.sanitizeAndCapLogPayload(bigLog.toString());

        assertTrue(sanitized.length() <= LogsTool.MAX_LOG_PAYLOAD_CHARS,
                "Output length (" + sanitized.length() + ") must not exceed " + LogsTool.MAX_LOG_PAYLOAD_CHARS);
        assertTrue(sanitized.contains("[truncated"));
    }

    @Test
    @DisplayName("searchLogsByTraceId falls back to simulation when live Loki is unreachable")
    void searchLogsByTraceIdFallsBack() {
        when(simulationService.getLogsForService("order-service"))
                .thenReturn("ERROR traceId=abc123456789 ReadTimeoutException downstream payment timed out");

        String result = logsTool.searchLogsByTraceId("abc123456789");

        assertNotNull(result);
        assertTrue(result.contains("ReadTimeoutException"));
    }
}
