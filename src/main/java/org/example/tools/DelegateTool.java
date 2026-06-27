package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import org.example.agent.SubagentRunner;
import org.example.model.SubagentResult;
import org.example.model.SubagentSpec;
import static org.example.model.StringConstants.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * The coordinator's ONLY mechanism for getting work done by a subagent.
 */
public final class DelegateTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(DelegateTool.class);
    
    private final Map<String, SubagentSpec> availableRoles;
    private final SubagentRunner subagentRunner;

    public DelegateTool(Map<String, SubagentSpec> availableRoles, SubagentRunner subagentRunner) {
        this.availableRoles = availableRoles;
        this.subagentRunner = subagentRunner;
    }

    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name("delegate_to_subagent")
                .description("Delegate a single, self-contained subtask to a specialist subagent role. " +
                        "Available roles: " + String.join(", ", availableRoles.keySet()) + ". " +
                        "The subagent has NO access to this conversation's history — the task_description " +
                        "must include all context, constraints, and the exact output you need, written as if " +
                        "briefing someone who knows nothing about this conversation. " +
                        "Prefer delegating broad, independent sub-questions over many tiny overlapping ones: " +
                        "decomposing a research topic into too many narrow slices risks missing connections " +
                        "between them and leaving gaps no single subagent was asked to cover.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                ROLE, Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "Which subagent role to invoke: " +
                                                String.join(", ", availableRoles.keySet())
                                ),
                                TASK_DESCRIPTION, Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "A fully self-contained brief for the subagent: " +
                                                "what to find/do, why it matters, any constraints, and the exact form the answer should take. " +
                                                "Assume the subagent starts with zero context beyond this text."
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of(ROLE, TASK_DESCRIPTION)))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) {
        String role = input.path(ROLE).asText("");
        String taskDescription = input.path(TASK_DESCRIPTION).asText("");

        SubagentSpec spec = availableRoles.get(role);
        if (spec == null) {
            // Expected failure: tell the coordinator what roles actually exist
            // so it can self-correct, rather than throwing.
            return String.format(
                    "{\"error\": \"unknown subagent role '%s'. Available roles: %s\"}",
                    role.replace("\"", "'"), String.join(", ", availableRoles.keySet()));
        }
        if (taskDescription.isBlank()) {
            return "{\"error\": \"task_description was empty — the subagent has no other context to work from\"}";
        }

        log.info("Coordinator delegating to subagent '{}': {}", role,
                taskDescription.length() > 120 ? taskDescription.substring(0, 120) + "..." : taskDescription);

        SubagentResult result = subagentRunner.run(spec, taskDescription);

        if (result.isError()) {
            return String.format(
                    "{\"subagent\": \"%s\", \"error\": \"%s\"}",
                    role, result.errorMessage().replace("\"", "'"));
        }

        // Escape for JSON embedding without a full JSON library round-trip,
        // since the output is free-form subagent text.
        String escaped = result.output() == null ? "" : result.output()
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n");

        return String.format(
                "{\"subagent\": \"%s\", \"completed_normally\": %s, \"output\": \"%s\"}",
                role, result.completedNormally(), escaped);
    }
}
