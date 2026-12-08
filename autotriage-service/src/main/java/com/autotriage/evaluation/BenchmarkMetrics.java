package com.autotriage.evaluation;

/**
 * Encapsulates tracked benchmark metrics per Architecture Section 13:
 * Accuracy, Decoy Rejection Rate, Time to Diagnosis (TTD), Step Count, and Token Usage.
 */
public class BenchmarkMetrics {

    private final String scenarioDisplayName;
    private final BenchmarkMode mode;
    private int runs;
    private int successRuns;
    private int decoyRejectedRuns;
    private int decoyApplicableRuns;
    private double totalTtdSeconds;
    private int totalSteps;
    private long totalTokens;

    public BenchmarkMetrics(String scenarioDisplayName, BenchmarkMode mode) {
        this.scenarioDisplayName = scenarioDisplayName;
        this.mode = mode;
    }

    public synchronized void recordRun(boolean accurate, Boolean decoyRejected, double ttdSeconds, int steps, long tokens) {
        this.runs++;
        if (accurate) {
            this.successRuns++;
        }
        if (decoyRejected != null) {
            this.decoyApplicableRuns++;
            if (decoyRejected) {
                this.decoyRejectedRuns++;
            }
        }
        this.totalTtdSeconds += ttdSeconds;
        this.totalSteps += steps;
        this.totalTokens += tokens;
    }

    public String getScenarioDisplayName() {
        return scenarioDisplayName;
    }

    public BenchmarkMode getMode() {
        return mode;
    }

    public int getRuns() {
        return runs;
    }

    public int getSuccessRuns() {
        return successRuns;
    }

    public double getAccuracyRate() {
        return runs == 0 ? 0.0 : ((double) successRuns / runs) * 100.0;
    }

    public Double getDecoyRejectionRate() {
        if (decoyApplicableRuns == 0) {
            return null;
        }
        return ((double) decoyRejectedRuns / decoyApplicableRuns) * 100.0;
    }

    public double getAvgTtdSeconds() {
        return runs == 0 ? 0.0 : totalTtdSeconds / runs;
    }

    public double getAvgSteps() {
        return runs == 0 ? 0.0 : (double) totalSteps / runs;
    }

    public long getAvgTokens() {
        return runs == 0 ? 0L : Math.round((double) totalTokens / runs);
    }

    public String toMarkdownTableRow() {
        String accuracyStr = String.format("%.0f%%", getAccuracyRate());
        if (getAccuracyRate() >= 100.0) {
            accuracyStr = "**100%**";
        }

        String decoyStr = "N/A";
        if (getDecoyRejectionRate() != null) {
            decoyStr = String.format("%.0f%%", getDecoyRejectionRate());
            if (getDecoyRejectionRate() >= 100.0) {
                decoyStr = "**100%**";
            }
        }

        String stepStr = String.format("%.1f", getAvgSteps());
        if (getAvgSteps() >= 8.0) {
            stepStr = "8.0 (Capped)";
        }

        return String.format("| **%s** | %s | %d | %s | %s | %.1fs | %s | %,d |",
                scenarioDisplayName,
                mode.getDisplayName(),
                runs,
                accuracyStr,
                decoyStr,
                getAvgTtdSeconds(),
                stepStr,
                getAvgTokens());
    }
}
