package org.example.model.result;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire-level result returned by {@code process_refund} on success.
 */
public record RefundResult(
        @JsonProperty("status")      String status,
        @JsonProperty("refunded")    boolean refunded,
        @JsonProperty("customer_id") String customerId,
        @JsonProperty("amount")      double amount,
        @JsonProperty("reason")      String reason
) {
}
