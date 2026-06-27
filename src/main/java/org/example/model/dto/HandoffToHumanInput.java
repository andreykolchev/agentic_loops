package org.example.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Wire-level input for the {@code handoff_to_human} tool. Nullable fields
 * ({@code refundAmount}, {@code urgency}) are left as boxed types so
 * Jackson can deserialize an absent property to {@code null}; the domain
 * record {@code EscalationHandoff} wraps them in {@code Optional}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record HandoffToHumanInput(
        @JsonProperty("customer_id")         String customerId,
        @JsonProperty("issue_summary")       String issueSummary,
        @JsonProperty("root_cause")          String rootCause,
        @JsonProperty("recommended_action")  String recommendedAction,
        @JsonProperty("refund_amount")       Double refundAmount,
        @JsonProperty("urgency")             String urgency,
        @JsonProperty("supporting_evidence") List<EvidenceItem> supportingEvidence
) {
}
