package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.WorkflowState;
import org.example.model.dto.GetCustomerInput;
import org.example.model.result.CustomerRecord;

import java.util.List;
import java.util.Map;

import static org.example.model.StringConstants.*;

/**
 * Verifies a customer by ID and — on success — writes the
 * {@link org.example.model.StringConstants#CUSTOMER_VERIFIED customer_verified} fact into
 * {@link WorkflowState}. This is the <b>only</b> writer of that fact; no
 * other tool, and certainly no model output, can set it. That single-writer
 * invariant is what lets the workflow gate trust it as a prerequisite for
 * {@code process_refund}.
 */
public final class GetCustomerTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Tiny mock customer DB. Replace with a real lookup in production. */
    private static final Map<String, CustomerRecord> CUSTOMERS = Map.of(
            "CUST-12345", new CustomerRecord("CUST-12345", "Ada Lovelace", "ada@example.com", true),
            "CUST-67890", new CustomerRecord("CUST-67890", "Alan Turing",  "alan@example.com", true)
    );

    private final WorkflowState state;

    public GetCustomerTool(WorkflowState state) {
        this.state = state;
    }

    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name(GET_CUSTOMER)
                .description("Verify a customer by ID and retrieve their record. " +
                        "MUST be called and succeed before any financial operation " +
                        "(e.g. process_refund) on that customer.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                "customer_id", Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "Customer ID, e.g. 'CUST-12345'"
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of("customer_id")))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) throws Exception {
        GetCustomerInput in = MAPPER.treeToValue(input, GetCustomerInput.class);
        String customerId = in.customerId();
        if (customerId == null || customerId.isEmpty()) {
            // Expected failure (bad input): return a description so the
            // model can re-ask the user or retry, rather than throwing.
            return "Error: 'customer_id' is required.";
        }

        CustomerRecord customer = CUSTOMERS.get(customerId);
        if (customer == null) {
            // Expected failure (not found). Note: state is NOT written.
            return "Error: no customer found with id '" + customerId + "'.";
        }

        // ONLY on a real successful lookup do we write the verified fact.
        // Anything that bypassed this path — including the model claiming
        // it verified the customer — will leave the fact absent and the
        // refund gate will (correctly) block.
        state.setFact(CUSTOMER_VERIFIED, customer);

        return MAPPER.writeValueAsString(customer);
    }
}
