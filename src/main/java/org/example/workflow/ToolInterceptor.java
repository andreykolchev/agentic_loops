package org.example.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.model.WorkflowState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Adapts a list of {@link ToolGate}s plus a shared {@link WorkflowState}
 * to the {@link ToolInterceptor} seam exposed by
 * {@code AgentRunner}. Each gate is consulted before its named tool runs;
 * the first one to return a block reason short-circuits the call.
 *
 * <p>Gates are deliberately stateless w.r.t. completion tracking — they
 * only read {@link WorkflowState}. The state is mutated exclusively by
 * trusted tool code (see {@code GetCustomerTool}), which is what prevents
 * the model from spoofing a prerequisite by simply renaming a request.
 */
public final class ToolInterceptor {

    private static final Logger log = LoggerFactory.getLogger(ToolInterceptor.class);

    private final WorkflowState state;
    private final List<ToolGate> gates = new ArrayList<>();

    public ToolInterceptor(WorkflowState state) {
        this.state = state;
    }

    public ToolInterceptor addGate(ToolGate gate) {
        gates.add(gate);
        return this;
    }

    public WorkflowState state() {
        return state;
    }

    public Optional<String> beforeToolCall(String toolName, JsonNode input) {
        for (ToolGate gate : gates) {
            if (gate.toolName().equals(toolName)) {
                Optional<String> denial = gate.check(input, state);
                if (denial.isPresent()) {
                    log.info("Gate blocked '{}': {}", toolName, denial.get());
                    return denial;
                }
            }
        }
        return Optional.empty();
    }

    public void afterToolCall(String toolName, JsonNode input, String result, boolean isError) {
        // No-op: state writes happen inside trusted tool code, not here.
        // Centralizing writes in the tools keeps the "only trusted code
        // can produce a fact" invariant easy to audit.
    }
}
