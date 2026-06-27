# Agentic Loop — Java (Anthropic Java SDK)

A minimal, production-shaped implementation of the agentic loop lifecycle with deterministic workflow enforcement, using the official `anthropic-java` SDK (`com.anthropic:anthropic-java:2.40.1`).

## What this demonstrates

- **The core agentic loop**: `AgentRunner` handles the `while(true)` loop, tool execution, and conversation history management.
- **Robust stop conditions**: Uses `stop_reason` (e.g., `tool_use`, `end_turn`) instead of brittle text parsing.
- **Clean tool abstraction**: `AgentTool` allows for easy extension without modifying the core loop.
- **Batched tool results**: All tool outputs from a single turn are sent back to the model in a single message.
- **Workflow Enforcement**: Uses `ToolInterceptor` and `ToolGate` to block tools until prerequisites are met (e.g., verifying a customer before allowing a refund).
- **Trusted State**: Facts used by gates are written only by trusted tool code, preventing the model from "hallucinating" that a prerequisite is met.

## Architecture

The system follows a standard agentic loop augmented with an interception layer for deterministic control.

```mermaid
graph TD
    User([User Request]) --> Agent[AgentRunner Loop]
    Agent --> Claude{Claude}
    Claude -- "tool_use" --> Interceptor[ToolInterceptor]
    Interceptor -- "Gate blocked?" --> Deny[Return Error Result to Claude]
    Deny --> Claude
    Interceptor -- "Allowed" --> Tool[AgentTool.execute]
    Tool -- "Writes Fact" --> State[(WorkflowState)]
    Tool -- "Result" --> Agent
    Agent -- "Append Result" --> History[Conversation History]
    History --> Claude
    Claude -- "end_turn" --> Final([Final Answer])
```

### Workflow Enforcement Pattern

1. **Interception**: Before any tool is executed, `AgentRunner` calls the `ToolInterceptor`.
2. **Gating**: `ToolInterceptor` checks the requested tool against registered `ToolGate`s.
3. **Deterministic Feedback**: If a gate blocks a call (e.g., `ToolGate` finds a missing fact in `WorkflowState`), a failure message is returned to the model.
4. **Adaptive Recovery**: The model sees the error message, understands the missing prerequisite, calls the required tool (e.g., `get_customer`), and then retries the original operation.

### Anti-patterns deliberately avoided

| Anti-pattern | What this code does instead |
|---|---|
| Parsing assistant text for "I'm done" phrases | Checks `response.stopReason() == END_TURN` only. |
| Iteration cap as the *primary* stop condition | Cap exists only as a safety net (`MAX_ITERATIONS_SAFETY_NET`); hitting it throws. |
| Treating "response has a TextBlock" as "task complete" | Only `stop_reason == END_TURN` ends the loop. A turn can contain both text and tool calls. |
| Model-driven state management | Logic-driven state: the model can ask for an operation, but only trusted code can verify prerequisites. |

## Project layout

```
pom.xml
src/main/java/org/example/
  WorkflowMain.java           # entry point: wires everything together
  model/
    Customer.java             # represents a customer entity
    WorkflowState.java        # shared record of verified facts (trusted tool writes)
    EscalationHandoff.java    # structured data for human escalation
    StringConstants.java      # common JSON property names
  tools/
    AgentTool.java            # interface: toolDefinition() / execute()
    GetCustomerTool.java      # verifies customer (writes to state)
    ProcessRefundTool.java    # gated financial operation
    HandoffToHumanTool.java   # compiles escalation brief
  workflow/
    AgentRunner.java          # the core agentic loop
    ToolGate.java             # blocks a tool until a fact is present
    ToolInterceptor.java      # pre/post tool-call seam in AgentRunner
```

## Setup & Running

```bash
export ANTHROPIC_API_KEY=sk-ant-...
mvn package
java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.WorkflowMain \
    "I'm customer CUST-12345 and I was double-charged $40. Please refund me."
```

## Logging

The project uses SLF4J Simple. You can adjust the logging level in `src/main/resources/simplelogger.properties`. By default, it is set to `debug` to show the agent's internal reasoning and tool calls.

## Adding your own tool

1. Implement `AgentTool`.
2. (Optional) Register a `ToolGate` if the tool requires prerequisites.
3. Register the tool with `runner.registerTool(new MyTool())`.
4. Register the gate with `interceptor.addGate(new ToolGate(...))`.

See `GetCustomerTool.java` and `ProcessRefundTool.java` for concrete examples of tools that interact with the workflow state.
