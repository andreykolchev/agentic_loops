package org.example.model;

import java.util.List;
import java.util.Optional;

/**
 * Structured handoff record assembled by {@code HandoffToHumanTool} when
 * the model escalates a case to a human who cannot see the conversation.
 *
 * <p>Each piece of {@link Evidence} carries its source separately from its
 * content, so a human reviewer can verify each claim instead of trusting
 * the model's summary.
 */
public record EscalationHandoff(
        String customerId,
        String issueSummary,
        String rootCause,
        String recommendedAction,
        Optional<Double> refundAmount,
        Optional<String> urgency,
        List<Evidence> supportingEvidence
) {

    /**
     * One piece of supporting evidence. {@code sourceType} + {@code sourceRef}
     * together identify <i>where</i> the {@code content} claim came from
     * (e.g. ("record", "CUST-12345"), ("url", "https://..."),
     * ("document", "policy.pdf p.3")).
     */
    public record Evidence(String content, String sourceType, String sourceRef) {
    }
}
