package com.autotriage.evaluation;

/**
 * Benchmark evaluation execution modes defined in Architecture Section 13.
 */
public enum BenchmarkMode {
    WITH_RAG("With RAG", true),
    NO_RAG("No RAG", false);

    private final String displayName;
    private final boolean ragEnabled;

    BenchmarkMode(String displayName, boolean ragEnabled) {
        this.displayName = displayName;
        this.ragEnabled = ragEnabled;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isRagEnabled() {
        return ragEnabled;
    }
}
