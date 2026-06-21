# Agentic Loop — Java (Anthropic Java SDK)

A minimal, production-shaped implementation of the agentic loop lifecycle
using the official `anthropic-java` SDK (`com.anthropic:anthropic-java:2.40.1`).


## The Agentic Loop Lifecycle
The core loop is simple in shape but easy to get subtly wrong:

1. Send messages (with tools defined) to the Messages API
2. Inspect the response's `stop_reason`
3. If `stop_reason == "tool_use"`→ execute the requested `tool(s)`, append results, loop again
4. If `stop_reason == "end_turn"` → the model is `done`; return the `final` answer to the user

The critical design point: `stop_reason` is the `authoritative signal`, not anything you infer from the text Claude wrote.


## What this demonstrates

- **Lifecycle control flow** driven entirely by `stop_reason`:
  - `tool_use` → execute requested tool(s), append results, loop again
  - `end_turn` → done, return to caller
  - anything else (`max_tokens`, `stop_sequence`, `refusal`, `pause_turn`) →
    surfaced explicitly, never silently treated as success or as "tool_use"
- **Conversation history round-tripping**: every assistant turn (text *and*
  tool_use blocks) and every tool result is appended back into the message
  list so Claude can reason over its own prior actions on the next call.
- **Model-driven tool selection**: `AgentLoopService` never branches on a tool's
  *name* to decide what to do. It maintains a `Map<String, AgentTool>`
  registry and dispatches purely by whatever name Claude asked for. Adding a
  capability means implementing `AgentTool` and calling `.registerTool(...)`
  — no new `if`/`else` branches in the loop.

### Anti-patterns deliberately avoided

| Anti-pattern | What this code does instead |
|---|---|
| Parsing assistant text for "I'm done" phrases | Checks `response.stopReason()` only |
| Iteration cap as the *primary* stop condition | Cap exists only as a safety net (`MAX_ITERATIONS_SAFETY_NET`); hitting it throws, it's never treated as a successful completion |
| Treating "response has a TextBlock" as "task complete" | A turn can contain text *and* a `tool_use` block at once — only `stop_reason == END_TURN` ends the loop |

## Project layout

```
pom.xml
src/main/java/com/example/
  AgentLoopService.java   # the agent loop sevice
  AgentRunnerMain.java    # entry point
  tools/
    AgentTool.java        # interface: name/description/schema/execute
    GetWeatherTool.java   # example tool (mocked response)
    CalculateTool.java    # example tool with a tiny hand-rolled expression parser
```

## Setup

```bash
export ANTHROPIC_API_KEY=sk-ant-...
mvn package
java -jar target/agentic-loop-java-1.0.0.jar "What's the weather in Tokyo, and what's (45 + 15) / 4?"
```

## Adding your own tool

Implement `AgentTool`:

```java
public final class MyTool implements AgentTool {
    public String name() { return "my_tool"; }
    public String description() { return "What this tool does, for Claude."; }
    public JsonNode inputSchema() { /* build a JSON-schema ObjectNode */ }
    public String execute(JsonNode input) throws Exception { /* do the work */ }
}
```

Then register it:

```java
runner.registerTool(new MyTool());
```

`execute()` should return a description of the failure (as a string) for
*expected* failures (bad input, not-found lookups, etc.) rather than
throwing — that gives Claude something to reason about and possibly retry
with corrected input. Reserve thrown exceptions for genuinely unexpected
errors; `AgentLoopService` will catch those and turn them into an
`is_error: true` tool_result automatically.

## Notes on the SDK surface used

- `Tool.InputSchema.Properties` is a freeform `additionalProperty` map —
  built via `.putAdditionalProperty(name, JsonValue.from(schemaFragment))`,
  not a typed schema class.
- `MessageParam.Content` is a builder-level union; use
  `.contentOfBlockParams(List<ContentBlockParam>)` to attach mixed content
  (text + tool_use, or tool_result blocks).
- `ContentBlock` (response side) exposes `isText()/asText()` and
  `isToolUse()/asToolUse()` narrowing pairs, plus `Optional`-returning
  `.text()` / `.toolUse()` accessors if you prefer a stream-based style.
- `ToolUseBlock._input()` returns the raw `JsonValue` exactly as sent by
  Claude — used here both to feed your tool's `execute()` and to round-trip
  the same `tool_use` block back into history unmodified.

This SDK surface was verified against Anthropic's official Java SDK
documentation/examples (`anthropics/anthropic-sdk-java`,
`anthropics/skills` — `skills/claude-api/java/claude-api.md`) rather than
assumed from memory, since exact class/method names shift between SDK minor
versions.
