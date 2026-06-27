package org.example.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire-level input for the {@code process_refund} tool.
 */
public record ProcessRefundInput(
        @JsonProperty("customer_id") String customerId,
        @JsonProperty("amount")      double amount,
        @JsonProperty("reason")      String reason
) {
}
