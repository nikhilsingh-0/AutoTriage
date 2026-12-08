package com.autotriage.evaluation;

/**
 * Benchmark evaluation execution modes defined in Architecture Section 13.
 */
public enum BenchmarkMode {
    WITH_RAG("With RAG", true, true),
    NO_RAG("No RAG", false, true),
    WITH_DEPLOY_TOOL("With Deploy Tool", true, true),
    WITHOUT_DEPLOY_TOOL("Without Deploy Tool", true, false);

    private final String displayName;
    private final boolean ragEnabled;
    private final boolean deployToolEnabled;

    BenchmarkMode(String displayName, boolean ragEnabled, boolean deployToolEnabled) {
        this.displayName = displayName;
        this.ragEnabled = ragEnabled;
        this.deployToolEnabled = deployToolEnabled;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isRagEnabled() {
        return ragEnabled;
    }

    public boolean isDeployToolEnabled() {
        return deployToolEnabled;
    }
}
