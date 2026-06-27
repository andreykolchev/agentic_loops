package org.example.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One element of {@code supporting_evidence} in a {@code handoff_to_human}
 * call. Mirrors the wire schema; the domain twin is
 * {@code EscalationHandoff.Evidence}.
 */
public record EvidenceItem(
        @JsonProperty("content")     String content,
        @JsonProperty("source_type") String sourceType,
        @JsonProperty("source_ref")  String sourceRef
) {
}
