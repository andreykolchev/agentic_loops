package org.example.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.model.WorkflowState;

import java.util.Optional;

/**
 * Blocks a specific tool until a named fact is present in
 * {@link WorkflowState}. Canonical use: block {@code process_refund} until
 * {@code customer_verified} has been written by {@code GetCustomerTool}.
 */
public final class ToolGate {

    private final String toolName;
    private final String requiredFact;
    private final String blockReason;

    public ToolGate(String toolName, String requiredFact, String blockReason) {
        this.toolName = toolName;
        this.requiredFact = requiredFact;
        this.blockReason = blockReason;
    }

    public String toolName() {
        return toolName;
    }

    public Optional<String> check(JsonNode input, WorkflowState state) {
        if (state.hasFact(requiredFact)) {
            return Optional.empty();
        }
        return Optional.of(blockReason);
    }
}
