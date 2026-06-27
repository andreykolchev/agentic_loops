package org.example.model.result;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire-level result returned by {@code handoff_to_human} once the
 * escalation has been recorded.
 */
public record HandoffResult(
        @JsonProperty("status")         String status,
        @JsonProperty("handed_off")     boolean handedOff,
        @JsonProperty("customer_id")    String customerId,
        @JsonProperty("evidence_items") int evidenceItems
) {
}
