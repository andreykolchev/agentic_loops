# Agentic Loop — Java (Anthropic Java SDK)

A minimal, production-shaped implementation of the agentic loop lifecycle
using the official `anthropic-java` SDK (`com.anthropic:anthropic-java:2.40.1`).

## What this demonstrates

- **Lifecycle control flow** driven entirely by `stop_reason`:
  - `tool_use` → execute requested tool(s), append results, loop again
  - `end_turn` → done, return to caller
  - anything else (`max_tokens`, `stop_sequence`, `refusal`, `pause_turn`) →
    surfaced explicitly, never silently treated as success or as "tool_use"
- **Conversation history round-tripping**: every assistant turn (text *and*
  tool_use blocks) and every tool result is appended back into the message
  list so Claude can reason over its own prior actions on the next call.
- **Model-driven tool selection**: `AgentRunner` never branches on a tool's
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
src/main/java/org/example/
  AgentMain.java              # single-agent demo entry point
  MultiagentMain.java         # multi-agent (coordinator) demo entry point
  agent/
    AgentRunner.java          # the single-agent loop
    SubagentRunner.java       # runs one subagent task in full context isolation
  model/
    SubagentSpec.java         # subagent "role": name + system prompt + allowed tools
    SubagentResult.java       # condensed result handed back to the coordinator
  tools/
    AgentTool.java            # interface: toolDefinition() / execute()
    GetWeatherTool.java       # example tool (mocked response)
    CalculateTool.java        # example tool with a tiny hand-rolled expression parser
    DelegateTool.java         # the coordinator's only tool: dispatch to one subagent role
```

## Multi-agent: coordinator-subagent (hub-and-spoke)

`MultiagentMain` implements the pattern described in
Anthropic's own multi-agent research writeup: a coordinator ("lead agent")
decomposes a request, delegates independent subtasks to specialist
subagents running in parallel-capable isolated contexts, and synthesizes
their results — see
[How we built our multi-agent research system](https://www.anthropic.com/engineering/multi-agent-research-system).

### Architecture

```
                 ┌──────────────────┐
   user request →│   Coordinator    │→ final synthesized answer
                 │ (an AgentRunner) │
                 └────────┬─────────┘
                          │ delegate_to_subagent (the ONLY tool it has)
                          │ — every call routes through here —
              ┌───────────┼───────────┐
              ▼           ▼           ▼
        ┌──────────┐ ┌──────────┐ ┌──────────┐
        │ subagent │ │ subagent │ │ subagent │   each a fresh, isolated
        │  call 1  │ │  call 2  │ │  call 3  │   AgentRunner + conversation
        └──────────┘ └──────────┘ └──────────┘
```

### Step-by-step subagent flow

The diagram below walks through what happens, in order, from the moment
the user submits a request to the moment the coordinator returns the
final synthesized answer. Each numbered step corresponds to one concrete
action in the code — file references are given on the right.

```
  ┌───────────────────────────────────────────────────────────────────────────┐
  │ 1. User invokes MultiagentMain with a request string                      │  MultiagentMain.java
  │    └─► builds AgentRunner with subagent roles (weather, math, …)          │  MultiagentMain#main
  └───────────────────────────────┬───────────────────────────────────────────┘
                                  │ coordinator.run(userRequest)
                                  ▼
  ┌───────────────────────────────────────────────────────────────────────────┐
  │ 2. AgentRunner starts the agentic loop                                    │  AgentRunner#run
  └───────────────────────────────┬───────────────────────────────────────────┘
                                  ▼
  ┌───────────────────────────────────────────────────────────────────────────┐
  │ 3. LOOP: send conversation + tools (only delegate_to_subagent) to Claude  │  AgentRunner#sendRequest
  │    └─► inspect response.stopReason()                                      │
  └───────────────────────────────┬───────────────────────────────────────────┘
                                  ▼
                ┌─────────────────┴────────────────────┐
                │                                      │
         stop_reason ==                          stop_reason ==
            TOOL_USE                                END_TURN  ─────► 9. return final Message
                │                                       (other reasons surfaced explicitly)
                ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │ 4. For each tool_use block, AgentRunner looks up the tool by name           │  AgentRunner#executeOne
  │    └─► finds DelegateTool, calls DelegateTool.execute(input)                │  DelegateTool#execute
  └───────────────────────────────┬─────────────────────────────────────────────┘
                                  ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │ 5. DelegateTool resolves `role` -> SubagentSpec; validates task_description │  DelegateTool#execute
  │    └─► on unknown role / empty task: returns JSON error tool_result         │
  │        (no exception — coordinator self-corrects from the message)          │
  └───────────────────────────────┬─────────────────────────────────────────────┘
                                  ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │ 6. SubagentRunner.run(spec, taskDescription) builds a BRAND-NEW             │  SubagentRunner#run
  │    AgentRunner with an empty conversation list and the spec's tools.        │
  │    └─► fully isolated context — sees ONLY task_description, nothing of      │
  │        the coordinator's history or other subagents' results.               │
  └───────────────────────────────┬─────────────────────────────────────────────┘
                                  ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │ 7. The subagent runs its OWN agentic loop until stop_reason == END_TURN     │  AgentRunner#run
  │    └─► may call its domain tools (e.g. get_weather, calculate) zero or      │
  │        more times before producing a final text answer.                     │
  │    └─► returns a SubagentResult { output, completedNormally, errorMessage } │  SubagentResult
  │        Exceptions are caught and converted into an error result — they      │
  │        never propagate up into the coordinator's loop.                      │
  └───────────────────────────────┬─────────────────────────────────────────────┘
                                  ▼
  ┌─────────────────────────────────────────────────────────────────────────────┐
  │ 8. DelegateTool packages the SubagentResult as a JSON string and returns    │  DelegateTool#execute
  │    it. AgentRunner wraps it in a ToolResultBlockParam tagged with the       │  AgentRunner#executeOne
  │    matching tool_use_id, batches all tool_results into ONE user message,    │  AgentRunner#run
  │    appends it to the coordinator's conversation, and LOOPS BACK to step 3.  │
  └─────────────────────────────────────────────────────────────────────────────┘

  9. When Claude finally answers with stop_reason == END_TURN, the loop exits.
     The coordinator (the model, not Java) is the one that read every
     tool_result above and synthesized them into the final assistant text.
     MultiagentMain prints that text and the run is done.
```

Key invariants visible in the flow above:

- **Single dispatch point**: every delegation goes through step 4 → 5 →
  6. Subagents have no way to call each other (there is no spoke-to-spoke
  edge in the diagram).
- **Context isolation is structural, not advisory**: step 6 constructs a
  fresh `AgentRunner` with an empty `List<MessageParam>`. There is no
  knob to leak coordinator history into a subagent — the only channel is
  the `task_description` string.
- **Errors are data, not control flow**: steps 5 and 7 both convert
  failures into ordinary `tool_result` JSON. The coordinator's loop in
  step 8 sees them as normal results and can retry, reassign, or proceed
  with partial coverage on the next iteration of step 3.
- **Aggregation lives in the model**: no Java code merges subagent
  outputs. Step 9 happens because the coordinator model, having seen all
  prior `tool_result` blocks in its own conversation, writes the final
  text itself.

This is **hub-and-spoke**, not a mesh: subagents have no tool to call each
other and no visibility into one another's existence. All communication —
task assignment, results, and error handling — passes through the
coordinator via `DelegateTool`. If two subtasks are related, the
coordinator is the one that has to notice and pass relevant findings from
one subagent's result into the next subagent's `task_description`.

### Isolated context, explicitly

`SubagentRunner.run()` constructs a brand-new `AgentRunner` (fresh,
empty `List<MessageParam>`) on every single call:

```java
AgentRunner runner = new AgentRunner(client, model, spec.systemPrompt());
```

Nothing from the coordinator's conversation — not the original user
request, not earlier subagent results, not the coordinator's own
reasoning — is automatically visible inside that conversation. The
*only* thing a subagent sees is whatever string the coordinator wrote
into `task_description` for that specific `delegate_to_subagent` call.
This is why `DelegateTool`'s description explicitly instructs the
coordinator to write self-contained briefs ("as if briefing someone who
knows nothing about this conversation") — there's no other channel for
context to reach a subagent.

Calling the same role (e.g. `"weather_subagent"`) twice produces two
unrelated conversations sharing only a system prompt and tool set, not one
subagent with memory of the first call.

### Decomposition, delegation, aggregation, and error handling

All four responsibilities are *driven by the coordinator model itself*,
not hardcoded in Java:

- **Decomposition** — guided by `MultiagentMain.COORDINATOR_SYSTEM_PROMPT`,
  which is also where the narrow-decomposition mitigation lives (see
  below). The coordinator decides how many subtasks to create and what
  they are.
- **Delegation** — every subtask becomes a `delegate_to_subagent`
  `tool_use` call; `DelegateTool.execute()` is the single dispatch point.
- **Aggregation** — subagent outputs return as ordinary `tool_result`
  blocks in the coordinator's *own* conversation. The coordinator (the
  model) reads all of them on its next turn and writes the final answer.
  No Java code stitches results together — that's a reasoning step, left
  to the model that has the full picture.
- **Error handling** — `SubagentRunner.run()` catches exceptions and
  returns a `SubagentResult` with `errorMessage` set instead of throwing;
  `DelegateTool` turns that into a `tool_result` describing the failure.
  The coordinator sees a normal (if unhappy) tool result and can decide
  to retry, reassign, or proceed with partial coverage — one subagent
  failing never crashes the orchestration.

### Risk: overly narrow task decomposition

A coordinator that splits a broad topic into too many narrow, disconnected
slices risks two related failures:

1. **Coverage gaps** — connections *between* slices belong to no
   subagent's task description, so nobody investigates them.
2. **Token/latency blowup without quality gain** — Anthropic's own
   findings note early systems spawning many subagents for simple
   queries, burning tokens without improving the answer.

This implementation mitigates (1) at the prompt level — it's fundamentally
a model-judgment problem, not something the plumbing can fix — via two
instructions in `MultiagentMain.COORDINATOR_SYSTEM_PROMPT`:

- "Prefer a small number of substantial, independent subtasks over many
  narrow, overlapping ones."
- An explicit pre-answer coverage check: *"does the combined subagent
  output actually cover the full scope of the original request, or did
  the decomposition leave gaps?"* — pushing the coordinator to delegate a
  follow-up subtask rather than silently submit an incomplete answer.

If you need a harder guarantee than prompting can give, the natural next
step is a verification pass: a dedicated `coverage_check_subagent` (or a
second pass by the coordinator itself) that's specifically asked "what
does the original request ask for that none of these results address?"
before the final answer is returned.

### Running the multi-agent demo

```bash
export ANTHROPIC_API_KEY=sk-ant-...
mvn package
java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.MultiagentMain \
  "Compare the weather in Tokyo and Wroclaw, and tell me what (72-18)/3 is."
```

Watch the logs (`DelegateTool` logs each delegation, `AgentRunner` logs
each iteration's `stop_reason`) to see the coordinator's loop calling
`delegate_to_subagent` for the weather role and the math role as separate,
isolated conversations, then synthesizing both results into one answer.

## Setup

```bash
export ANTHROPIC_API_KEY=sk-ant-...
mvn package
java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.AgentMain \
  "What's the weather in Tokyo, and what's (45 + 15) / 4?"
```

## Adding your own tool

Implement `AgentTool` (using `import static org.example.model.StringConstants.*;` for brevity):

```java
public final class MyTool implements AgentTool {
    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name("my_tool")
                .description("What this tool does, for Claude.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                "some_arg", Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "What this argument means, for Claude."
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of("some_arg")))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) throws Exception { /* do the work */ }
}
```

Then register it:

```java
runner.registerTool(new MyTool());
```

The tool definition is passed directly into the SDK's `MessageCreateParams` builder without any intermediate conversion.

`execute()` should return a description of the failure (as a string) for
*expected* failures (bad input, not-found lookups, etc.) rather than
throwing — that gives Claude something to reason about and possibly retry
with corrected input. Reserve thrown exceptions for genuinely unexpected
errors; `AgentRunner` will catch those and turn them into an
`is_error: true` tool_result automatically.

## Notes on the SDK surface used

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
