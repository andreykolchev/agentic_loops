package org.example.model;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Harness-controlled record of <i>verified</i> facts produced by trusted
 * tool code during a workflow run. The model cannot write to this state —
 * only Java code in trusted tools (e.g. {@code GetCustomerTool}) is allowed
 * to set facts here. That asymmetry is what makes prerequisite checks
 * deterministic: there is no path by which the model can "claim" a
 * verification happened without the real tool having actually run.
 */
public final class WorkflowState {

    private final Map<String, Object> facts = new HashMap<>();

    public void setFact(String key, Object value) {
        facts.put(key, value);
    }

    public boolean hasFact(String key) {
        return facts.containsKey(key);
    }

    public Optional<Object> getFact(String key) {
        return Optional.ofNullable(facts.get(key));
    }

    public void clear() {
        facts.clear();
    }
}
