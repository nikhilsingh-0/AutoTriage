package com.autotriage.simulator.payment;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;

import com.autotriage.simulator.payment.dto.ChaosStatusResponse;
import com.autotriage.simulator.payment.dto.FailureMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class FailureModeState {

    private static final Logger log = LoggerFactory.getLogger(FailureModeState.class);

    private final AtomicReference<FailureMode> mode;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicReference<Instant> activatedAt = new AtomicReference<>(Instant.now());

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    // Background workers holding DB connections for DB_POOL_EXHAUSTION
    private final List<Connection> heldConnections = Collections.synchronizedList(new ArrayList<>());
    private ExecutorService poolHogExecutor;

    public FailureModeState(
            ObjectProvider<DataSource> dataSourceProvider,
            ObjectProvider<JdbcTemplate> jdbcTemplateProvider,
            @Value("${simulator.failure-mode:NORMAL}") FailureMode initialMode) {
        this.dataSource = dataSourceProvider.getIfAvailable();
        this.jdbcTemplate = jdbcTemplateProvider.getIfAvailable();
        this.mode = new AtomicReference<>(initialMode);
    }

    public FailureMode currentMode() {
        return mode.get();
    }

    public synchronized void setMode(FailureMode nextMode) {
        FailureMode previousMode = mode.get();
        log.info("Transitioning chaos failure mode from {} to {}", previousMode, nextMode);

        // Cleanup actions when leaving previous mode
        if (previousMode == FailureMode.DB_POOL_EXHAUSTION && nextMode != FailureMode.DB_POOL_EXHAUSTION) {
            stopDbPoolExhaustion();
        }

        mode.set(nextMode);
        activatedAt.set(Instant.now());
        requestCount.set(0);

        // Actions when entering new mode
        if (nextMode == FailureMode.DB_POOL_EXHAUSTION) {
            startDbPoolExhaustion();
        } else if (nextMode == FailureMode.BAD_DEPLOY_REGRESSION) {
            recordDeploymentRegression("v2.1.0", "a1b2c3d", "Refactor payment verification to query customer history sequentially (N+1 query pattern)");
        } else if (nextMode == FailureMode.NORMAL && previousMode == FailureMode.BAD_DEPLOY_REGRESSION) {
            recordDeploymentRegression("v2.0.4", "f8e7d6c", "Rollback to stable payment processing release");
        }
    }

    public boolean shouldFailPayment() {
        return mode.get() == FailureMode.PAYMENT_ERRORS && requestCount.incrementAndGet() % 2 == 0;
    }

    private synchronized void startDbPoolExhaustion() {
        if (dataSource == null) {
            log.warn("DataSource is null, skipping live DB pool exhaustion");
            return;
        }

        stopDbPoolExhaustion(); // Ensure clean slate
        log.warn("INITIATING DB_POOL_EXHAUSTION: Spawning background workers running 'SELECT pg_sleep(30)' to saturate HikariCP pool");

        // Spawn 12 workers to exhaust standard 10-connection pool
        int workersCount = 12;
        poolHogExecutor = Executors.newFixedThreadPool(workersCount);

        for (int i = 0; i < workersCount; i++) {
            final int workerId = i + 1;
            poolHogExecutor.submit(() -> {
                while (mode.get() == FailureMode.DB_POOL_EXHAUSTION && !Thread.currentThread().isInterrupted()) {
                    try {
                        log.debug("Worker #{} requesting connection to sleep...", workerId);
                        Connection conn = dataSource.getConnection();
                        heldConnections.add(conn);
                        try (Statement stmt = conn.createStatement()) {
                            stmt.execute("SELECT pg_sleep(30);");
                        } finally {
                            heldConnections.remove(conn);
                            try {
                                conn.close();
                            } catch (Exception ignored) {
                            }
                        }
                    } catch (Exception e) {
                        log.debug("Worker #{} connection sleep loop note: {}", workerId, e.getMessage());
                        try {
                            Thread.sleep(500);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            });
        }
    }

    private synchronized void stopDbPoolExhaustion() {
        log.info("Terminating DB pool exhaustion workers and releasing held connections");
        if (poolHogExecutor != null) {
            poolHogExecutor.shutdownNow();
            poolHogExecutor = null;
        }

        for (Connection conn : heldConnections) {
            try {
                conn.close();
            } catch (Exception ignored) {
            }
        }
        heldConnections.clear();
    }

    private void recordDeploymentRegression(String version, String commitSha, String summary) {
        if (jdbcTemplate != null) {
            try {
                jdbcTemplate.update("""
                        INSERT INTO service_deployment (service, version, deployed_at, git_commit_sha, change_summary)
                        VALUES (?, ?, NOW(), ?, ?)
                        """, "payment-service", version, commitSha, summary);
                log.info("Recorded deployment event in service_deployment table: version={} commit={}", version, commitSha);
            } catch (Exception e) {
                log.debug("Could not record deployment event to service_deployment table ({}): {}", e.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    public ChaosStatusResponse getStatus() {
        FailureMode current = mode.get();
        String description = switch (current) {
            case NORMAL -> "Normal operation without injected faults";
            case DB_POOL_EXHAUSTION -> "HikariCP database connection pool starvation via background worker sleep queries";
            case BAD_DEPLOY_REGRESSION -> "Unindexed N+1 query loop regression on /payments deployed under version v2.1.0";
            case DOWNSTREAM_TIMEOUT -> "Artificial 5000ms delay in payment handler triggering upstream gateway timeout";
            case AUTH_CONFIG_ROTATION_FAULT -> "Payment gateway credential mismatch throwing PaymentGatewayAuthException";
            case PAYMENT_SLOW -> "Legacy slow response delay mode";
            case PAYMENT_ERRORS -> "Legacy intermittent 500 error mode";
            case INVENTORY_DOWN -> "Legacy inventory failure mode";
        };

        Map<String, Object> details = new HashMap<>();
        details.put("activeConnectionsHeld", heldConnections.size());
        details.put("requestsProcessedUnderMode", requestCount.get());

        return new ChaosStatusResponse(current, description, activatedAt.get(), details);
    }
}
