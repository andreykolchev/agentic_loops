package org.example.tools;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A single capability Claude can invoke during the agentic loop.
 *
 * Deliberately minimal: a name, a JSON-schema description for the model,
 * and an execute() method. The loop itself never branches on tool name —
 * it just looks up the Tool by name and calls execute(). This is what keeps
 * tool selection "model-driven" rather than a hardcoded decision tree: adding
 * a new capability means registering a new Tool, not editing if/else branches
 * in the loop.
 */
public interface AgentTool {

    /** Unique tool name, exactly as advertised to Claude. */
    String name();

    /** Human-readable description Claude uses to decide *when* to call this tool. */
    String description();

    /**
     * JSON Schema (as a JsonNode) describing the tool's expected input shape.
     * Passed straight into Tool.InputSchema in the SDK.
     */
    JsonNode inputSchema();

    /**
     * Executes the tool given the input Claude provided.
     * Implementations should never throw for "expected" failures (e.g. a
     * lookup miss) — instead return a result describing the failure so
     * Claude can reason about it. Throw only for truly unexpected errors;
     * the runner will convert those into an is_error tool_result.
     */
    String execute(JsonNode input) throws Exception;
}
