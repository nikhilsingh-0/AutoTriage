package com.autotriage.investigation;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

/**
 * Custom tool delegator that intercepts every tool execution for step budgeting
 * and audit persistence (Architecture Section 8).
 */
public class InvestigationToolCallback implements ToolCallback {

    private final String incidentId;
    private final ToolCallback delegate;
    private final ToolInterceptor interceptor;

    public InvestigationToolCallback(String incidentId, ToolCallback delegate, ToolInterceptor interceptor) {
        this.incidentId = incidentId;
        this.delegate = delegate;
        this.interceptor = interceptor;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return interceptor.execute(
                incidentId,
                delegate.getToolDefinition().name(),
                toolInput,
                () -> delegate.call(toolInput)
        );
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        return interceptor.execute(
                incidentId,
                delegate.getToolDefinition().name(),
                toolInput,
                () -> delegate.call(toolInput, toolContext)
        );
    }

    public String getIncidentId() {
        return incidentId;
    }

    public ToolCallback getDelegate() {
        return delegate;
    }
}
