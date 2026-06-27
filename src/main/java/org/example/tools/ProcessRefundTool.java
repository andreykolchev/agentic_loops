package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.WorkflowState;
import org.example.model.result.CustomerRecord;
import org.example.model.dto.ProcessRefundInput;
import org.example.model.result.RefundResult;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.example.model.StringConstants.*;

/**
 * Gated financial operation: issues a refund for a customer.
 *
 * <p>Defense in depth: even though {@code ToolInterceptor} already blocks
 * this tool until {@code customer_verified} is set, the tool <i>also</i>
 * re-checks the same fact itself. That way a misconfigured enforcer or a
 * forgotten gate registration can't silently allow an unverified refund.
 *
 * <p>Additionally, the tool confirms that the requested {@code customer_id}
 * matches the verified customer record — verifying customer A and then
 * asking for a refund on customer B must not be authorized.
 */
public final class ProcessRefundTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WorkflowState state;

    public ProcessRefundTool(WorkflowState state) {
        this.state = state;
    }

    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name(PROCESS_REFUND)
                .description("Issue a refund to a verified customer. Requires get_customer " +
                        "to have been called successfully first for the same customer_id.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                "customer_id", Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "ID of the verified customer to refund."
                                ),
                                "amount", Map.of(
                                        TYPE, TYPE_NUMBER,
                                        DESCRIPTION, "Refund amount in the customer's billing currency."
                                ),
                                "reason", Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "Short reason for the refund."
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of("customer_id", "amount", "reason")))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) throws Exception {
        ProcessRefundInput in = MAPPER.treeToValue(input, ProcessRefundInput.class);
        String customerId = in.customerId();
        double amount = in.amount();
        String reason = in.reason();

        if (customerId == null || customerId.isEmpty()
                || amount <= 0.0
                || reason == null || reason.isEmpty()) {
            return "Error: 'customer_id', positive 'amount', and 'reason' are all required.";
        }

        // Defense-in-depth re-check: even if the enforcer didn't block us
        // (misconfiguration), refuse to run without a verified customer.
        Optional<Object> verified = state.getFact(CUSTOMER_VERIFIED);
        if (verified.isEmpty()) {
            return "Error: refund refused — no verified customer in workflow state. " +
                    "Call get_customer first.";
        }

        CustomerRecord customerRecord = (CustomerRecord) verified.get();
        if (!customerRecord.id().equals(customerId)) {
            // Verifying customer A must NOT authorize a refund for customer B.
            return "Error: refund refused — verified customer (" + customerRecord.id() +
                    ") does not match refund target (" + customerId + ").";
        }

        // In a real system this would call out to a payments backend.
        return MAPPER.writeValueAsString(
                new RefundResult("refunded", true, customerId, amount, reason)
        );
    }
}
