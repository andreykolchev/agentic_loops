package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.tools.AgentTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

/**
 * Drives the agentic loop lifecycle described in the task brief:
 *
 *   1. Send the current conversation + tool definitions to Claude.
 *   2. Inspect stop_reason on the response.
 *      - "tool_use"  -> execute every requested tool, append all results
 *                       as a single user message, and loop again.
 *      - "end_turn"  -> Claude has nothing further to do; return.
 *      - anything else (max_tokens, stop_sequence, refusal, pause_turn) ->
 *                       surfaced explicitly, never silently treated as done.
 *
 * Deliberately AVOIDED anti-patterns (see class-level notes inline below):
 *   - No parsing of assistant text to detect "completion phrases".
 *   - No use of an iteration counter as the *primary* stop condition —
 *     it exists only as a safety net against runaway loops.
 *   - No check on "does content contain a TextBlock" to decide we're done;
 *     a turn can contain text AND a tool_use block simultaneously.
 *
 * Tool *selection* is entirely model-driven: this class never inspects
 * tool names to decide what to do next. It looks up whichever tool Claude
 * asked for in a registry and executes it. Adding a new capability means
 * registering a new AgentTool, not adding a branch here.
 */
public final class AgentLoopService {

    private static final Logger log = LoggerFactory.getLogger(AgentLoopService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Safety net only. The loop's real stop condition is stop_reason == END_TURN. */
    private static final int MAX_ITERATIONS_SAFETY_NET = 50;

    private final AnthropicClient client;
    private final Model model;
    private final String systemPrompt;
    private final Map<String, AgentTool> toolRegistry = new HashMap<>();

    public AgentLoopService(AnthropicClient client, Model model, String systemPrompt) {
        this.client = client;
        this.model = model;
        this.systemPrompt = systemPrompt;
    }

    public AgentLoopService registerTool(AgentTool tool) {
        toolRegistry.put(tool.name(), tool);
        return this;
    }

    /**
     * Runs the loop to completion for a single user request and returns
     * Claude's final assistant message (the one whose stop_reason was end_turn).
     */
    public Message run(String userMessage) {
        List<MessageParam> conversation = new ArrayList<>();
        conversation.add(MessageParam.builder()
                .role(MessageParam.Role.USER)
                .content(userMessage)
                .build());

        int iteration = 0;

        while (true) {
            iteration++;
            if (iteration > MAX_ITERATIONS_SAFETY_NET) {
                // This is a safety net against runaway/looping behavior, NOT
                // the mechanism we use to decide the task is "done". Hitting
                // this means something is wrong and should be handled as a
                // failure case by the caller, not treated as a normal result.
                throw new IllegalStateException(
                        "Agentic loop exceeded safety-net iteration cap (" +
                        MAX_ITERATIONS_SAFETY_NET + ") without reaching end_turn");
            }

            Message response = sendRequest(conversation);
            if (log.isDebugEnabled()) {
                log.debug("Response JSON: {}", response.validate());
            }
            log.info("Iteration {} -> stop_reason={}", iteration, response.stopReason().orElse(null));

            // Append Claude's turn (text + any tool_use blocks) to history
            // exactly as returned, so the model can see its own prior
            // reasoning and tool calls on the next iteration.
            conversation.add(toAssistantMessageParam(response));

            StopReason stopReason = response.stopReason().orElse(null);

            if (StopReason.TOOL_USE.equals(stopReason)) {
                List<ContentBlockParam> toolResults = executeRequestedTools(response);
                conversation.add(MessageParam.builder()
                        .role(MessageParam.Role.USER)
                        .contentOfBlockParams(toolResults)
                        .build());
                continue; // loop again so Claude can reason over the new tool results
            }

            if (StopReason.END_TURN.equals(stopReason)) {
                return response; // task complete — this is the ONLY normal exit
            }

            // Any other stop_reason (MAX_TOKENS, STOP_SEQUENCE, REFUSAL, PAUSE_TURN, ...)
            // is NOT success and is NOT "tool_use" — surface it explicitly rather
            // than silently looping or silently returning as if it were done.
            log.warn("Loop ended on non-terminal stop_reason: {}. Returning to caller for explicit handling.", stopReason);
            return response;
        }
    }

    private Message sendRequest(List<MessageParam> conversation) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(model)
                .maxTokens(2048L)
                .system(systemPrompt)
                .messages(conversation);

        for (AgentTool tool : toolRegistry.values()) {
            builder.addTool(toJsonSchemaTool(tool));
        }
        MessageCreateParams params = builder.build();
        if (log.isDebugEnabled()) {
            log.debug("Request JSON: {}", params._body());
        }
        return client.messages().create(params);
    }

    /**
     * Converts our AgentTool's JsonNode schema into the SDK's Tool type.
     * Tool.InputSchema.Properties is a freeform additionalProperty map keyed
     * by field name -> JSON schema fragment (as JsonValue).
     */
    private Tool toJsonSchemaTool(AgentTool tool) {
        JsonNode schema = tool.inputSchema();

        var propsBuilder = Tool.InputSchema.Properties.builder();
        schema.path("properties").properties().forEach(entry ->
                propsBuilder.putAdditionalProperty(
                        entry.getKey(),
                        JsonValue.from(MAPPER.convertValue(entry.getValue(), Map.class))
                )
        );

        return Tool.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(Tool.InputSchema.builder()
                        .properties(propsBuilder.build())
                        .required(StreamSupport.stream(schema.path("required").spliterator(), false)
                                .map(JsonNode::asText)
                                .toList())
                        .build())
                .build();
    }

    /**
     * Executes every tool_use block in the response. Multiple tool calls in
     * one turn (parallel tool use) all get executed and their results are
     * batched into a single returned list — they must all go back together
     * in one user message, each tagged with the matching tool_use_id.
     */
    private List<ContentBlockParam> executeRequestedTools(Message response) {
        List<ContentBlockParam> results = new ArrayList<>();

        for (ContentBlock block : response.content()) {
            if (block.isToolUse()) {
                ToolUseBlock toolUse = block.asToolUse();
                results.add(executeOne(toolUse));
            }
            // TextBlock and any other block types are part of the same turn
            // but require no action here — their presence alongside a
            // tool_use block is normal and must not be mistaken for completion.
        }
        return results;
    }

    private ContentBlockParam executeOne(ToolUseBlock toolUse) {
        AgentTool tool = toolRegistry.get(toolUse.name());

        String resultContent;
        boolean isError = false;

        if (tool == null) {
            resultContent = "Error: no tool registered with name '" + toolUse.name() + "'";
            isError = true;
        } else {
            try {
                //toolUse._input() returns the raw JsonValue exactly as sent by Claude;
                JsonNode input = MAPPER.valueToTree(toolUse._input());
                resultContent = tool.execute(input);
            } catch (Exception e) {
                log.error("Tool '{}' threw an unexpected exception", toolUse.name(), e);
                resultContent = "Error: tool execution failed: " + e.getMessage();
                isError = true;
            }
        }

        ToolResultBlockParam toolResult = ToolResultBlockParam.builder()
                .toolUseId(toolUse.id())
                .content(resultContent)
                .isError(isError)
                .build();

        return ContentBlockParam.ofToolResult(toolResult);
    }

    /**
     * Converts an assistant Message response into a MessageParam for
     * re-insertion into history, preserving every block (text AND tool_use)
     * exactly as Claude produced them. Dropping text blocks here would lose
     * Claude's own reasoning trail between iterations.
     */
    private MessageParam toAssistantMessageParam(Message response) {
        List<ContentBlockParam> blocks = new ArrayList<>();
        for (ContentBlock block : response.content()) {
            if (block.isText()) {
                TextBlock text = block.asText();
                blocks.add(ContentBlockParam.ofText(
                        TextBlockParam.builder().text(text.text()).build()));
            } else if (block.isToolUse()) {
                ToolUseBlock toolUse = block.asToolUse();
                // Use the raw, untyped JsonValue accessor (_input()) to round-trip
                // the tool_use input exactly as Claude sent it — this is the
                // pattern the SDK's own beta examples use for re-submitting a
                // tool_use block in conversation history.
                blocks.add(ContentBlockParam.ofToolUse(
                        ToolUseBlockParam.builder()
                                .id(toolUse.id())
                                .name(toolUse.name())
                                .input(toolUse._input())
                                .build()));
            }
            // Other block types (thinking, etc.) can be added the same way
            // if/when you enable those features.
        }
        return MessageParam.builder()
                .role(MessageParam.Role.ASSISTANT)
                .contentOfBlockParams(blocks)
                .build();
    }
}
