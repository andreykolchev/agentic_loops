package org.example.tools;

import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A single capability Claude can invoke during the agentic loop.
 */
public interface AgentTool {

    /**
     * Returns the SDK's Tool definition for this tool.
     */
    Tool toolDefinition();

    /**
     * Executes the tool given the input Claude provided.
     */
    String execute(JsonNode input) throws Exception;
}
