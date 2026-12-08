package com.autotriage.investigation.tool;

public final class ScenarioContextHolder {

    private static final ThreadLocal<ScenarioContext> CONTEXT = new ThreadLocal<>();

    private ScenarioContextHolder() {
    }

    public static void setContext(String serviceName, String incidentTitle) {
        CONTEXT.set(new ScenarioContext(serviceName, incidentTitle));
    }

    public static ScenarioContext getContext() {
        return CONTEXT.get();
    }

    public static void clear() {
        CONTEXT.remove();
    }

    public record ScenarioContext(String serviceName, String incidentTitle) {
    }
}
