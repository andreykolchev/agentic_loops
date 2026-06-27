package org.example.model.result;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire-level result returned by {@code get_customer}. Carries the
 * {@code verified} flag so the model can see the lookup actually
 * succeeded (the workflow gate still relies on the harness-side
 * {@code WorkflowState} fact rather than this flag).
 */
public record CustomerRecord(
        @JsonProperty("id")       String id,
        @JsonProperty("name")     String name,
        @JsonProperty("email")    String email,
        @JsonProperty("verified") boolean verified
) {
}
