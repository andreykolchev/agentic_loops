package org.example.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire-level input for the {@code get_customer} tool. Field names match
 * the JSON schema advertised in {@code GetCustomerTool#toolDefinition()}.
 */
public record GetCustomerInput(
        @JsonProperty("customer_id") String customerId
) {
}
