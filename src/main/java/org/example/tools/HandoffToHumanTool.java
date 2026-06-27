package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.EscalationHandoff;
import org.example.model.dto.EvidenceItem;
import org.example.model.dto.HandoffToHumanInput;
import org.example.model.result.HandoffResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.example.model.StringConstants.*;

/**
 * Compiles a structured {@link EscalationHandoff} for a human reviewer who
 * cannot see the model's conversation. The tool's input schema <i>is</i>
 * the handoff protocol: required customer/summary/cause/action plus an
 * evidence array where every item carries content + source_type +
 * source_ref so each claim is independently verifiable.
 */
public final class HandoffToHumanTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(HandoffToHumanTool.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Consumer<EscalationHandoff> sink;

    public HandoffToHumanTool(Consumer<EscalationHandoff> sink) {
        this.sink = sink;
    }

    /** Default sink: just log the handoff (the demo's behavior). */
    public HandoffToHumanTool() {
        this(handoff -> log.info("=== Escalation handoff ===\n{}", handoff));
    }

    @Override
    public Tool toolDefinition() {
        Map<String, Object> evidenceItemSchema = Map.of(
                TYPE, TYPE_OBJECT,
                PROPERTIES, Map.of(
                        "content",     Map.of(TYPE, TYPE_STRING, DESCRIPTION, "The claim or fact being recorded."),
                        "source_type", Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Kind of source: 'record', 'url', 'document', etc."),
                        "source_ref",  Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Locator for the source: record ID, URL, document+page, etc.")
                ),
                REQUIRED, List.of("content", "source_type", "source_ref")
        );

        Map<String, Object> properties = Map.of(
                "customer_id",        Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Verified customer ID this case concerns."),
                "issue_summary",      Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Short summary of the customer's problem."),
                "root_cause",         Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Best-evidenced root cause of the issue."),
                "recommended_action", Map.of(TYPE, TYPE_STRING, DESCRIPTION, "What the human should do next."),
                "refund_amount",      Map.of(TYPE, TYPE_NUMBER, DESCRIPTION, "Optional. Refund amount if relevant."),
                "urgency",            Map.of(TYPE, TYPE_STRING, DESCRIPTION, "Optional. e.g. 'low', 'normal', 'high'."),
                "supporting_evidence", Map.of(
                        TYPE, TYPE_ARRAY,
                        DESCRIPTION, "Each claim with its source, so the human can verify rather than trust.",
                        ITEMS, evidenceItemSchema
                )
        );

        return Tool.builder()
                .name(HANDOFF_TO_HUMAN)
                .description("Escalate this case to a human reviewer who cannot see the conversation. " +
                        "Provide a self-contained, fully-attributed brief.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(properties))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of(
                                "customer_id", "issue_summary", "root_cause",
                                "recommended_action", "supporting_evidence"
                        )))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) throws Exception {
        HandoffToHumanInput in = MAPPER.treeToValue(input, HandoffToHumanInput.class);

        if (isBlank(in.customerId()) || isBlank(in.issueSummary())
                || isBlank(in.rootCause()) || isBlank(in.recommendedAction())) {
            return "Error: 'customer_id', 'issue_summary', 'root_cause', and 'recommended_action' are all required.";
        }

        List<EvidenceItem> items = in.supportingEvidence();
        if (items == null || items.isEmpty()) {
            return "Error: 'supporting_evidence' must be a non-empty array; every claim must carry its source.";
        }

        List<EscalationHandoff.Evidence> evidence = new ArrayList<>(items.size());
        for (EvidenceItem item : items) {
            if (isBlank(item.content()) || isBlank(item.sourceType()) || isBlank(item.sourceRef())) {
                return "Error: each supporting_evidence item must have non-empty 'content', 'source_type', and 'source_ref'.";
            }
            evidence.add(new EscalationHandoff.Evidence(item.content(), item.sourceType(), item.sourceRef()));
        }

        EscalationHandoff handoff = new EscalationHandoff(
                in.customerId(),
                in.issueSummary(),
                in.rootCause(),
                in.recommendedAction(),
                Optional.ofNullable(in.refundAmount()),
                Optional.ofNullable(in.urgency()),
                evidence
        );
        sink.accept(handoff);

        return MAPPER.writeValueAsString(
                new HandoffResult("handed_off", true, in.customerId(), evidence.size())
        );
    }

    private static boolean isBlank(String s) {
        return s == null || s.isEmpty();
    }
}
