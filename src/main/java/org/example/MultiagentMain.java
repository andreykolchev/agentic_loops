package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.Model;
import org.example.agent.AgentRunner;
import org.example.agent.SubagentRunner;
import org.example.model.SubagentSpec;
import org.example.tools.CalculateTool;
import org.example.tools.DelegateTool;
import org.example.tools.GetWeatherTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Demo: a coordinator with two subagent roles —
 * - "weather_subagent": has access to GetWeatherTool only
 * - "math_subagent": has access to CalculateTool only
 * <p>
 * Run with:
 * export ANTHROPIC_API_KEY=sk-ant-...
 * mvn package
 * java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.MultiagentMain \\
 * "Compare the weather in Tokyo and Wroclaw, and tell me what (72-18)/3 is."
 */
public final class MultiagentMain {

    private static final Logger log = LoggerFactory.getLogger(MultiagentMain.class);

    private static final String COORDINATOR_SYSTEM_PROMPT = """
            You are a coordinator agent. You do not do research or analysis
            yourself — you decompose the user's request into subtasks and
            delegate each one to a specialist subagent using the
            delegate_to_subagent tool, then synthesize their results into a
            final answer.
            
            Decomposition guidance:
            - For broad or open-ended topics, first think about the full
              space of sub-questions before delegating. List the major
              angles a thorough answer would need to cover.
            - Prefer a small number of substantial, independent subtasks
              over many narrow, overlapping ones. Each subagent only sees
              the task description you give it — if you slice the topic too
              finely, important connections between slices can fall through
              the cracks because no single subagent (and not even you,
              unless you check) ends up covering them.
            - Before giving your final answer, explicitly check: does the
              combined subagent output actually cover the full scope of the
              original request, or did the decomposition leave gaps? If you
              find a gap, delegate another subtask to fill it before
              answering.
            - Each subagent starts with zero knowledge of this conversation.
              Every task_description must be self-contained: include
              background, constraints, and the exact output format you need.
            - You may call delegate_to_subagent multiple times, including
              multiple calls to the same role for different subtasks.
            """;

    private MultiagentMain() {
    }

    static void main(String[] args) {
        String userRequest = args.length > 0
                ? String.join(" ", args)
                : "Compare the current weather in Tokyo and Wroclaw, and separately tell me what (72 - 18) / 3 is.";

        AnthropicClient client = AnthropicOkHttpClient.fromEnv();

        Map<String, SubagentSpec> roles = Map.of(
                "weather_subagent", new SubagentSpec(
                        "weather_subagent",
                        "You are a focused weather-research subagent. You only answer the exact " +
                                "question you were given, using the get_weather tool as needed. Return a " +
                                "concise, self-contained summary — the coordinator will not see anything " +
                                "beyond what you return here.",
                        List.of(new GetWeatherTool())
                ),
                "math_subagent", new SubagentSpec(
                        "math_subagent",
                        "You are a focused arithmetic subagent. You only answer the exact " +
                                "calculation you were given, using the calculate tool. Return just the " +
                                "result and a one-line explanation.",
                        List.of(new CalculateTool())
                )
        );

        SubagentRunner subagentRunner = new SubagentRunner(client, Model.CLAUDE_HAIKU_4_5);
        DelegateTool delegateTool = new DelegateTool(new LinkedHashMap<>(roles), subagentRunner);

        AgentRunner coordinator = new AgentRunner(client, Model.CLAUDE_HAIKU_4_5, COORDINATOR_SYSTEM_PROMPT)
                .registerTool(delegateTool);

        Message finalResponse = coordinator.run(userRequest);
        var finalResponseStopReason = finalResponse.stopReason().map(Object::toString).orElse("none");
        log.info("\n=== Coordinator final answer (stop_reason={}) ===", finalResponseStopReason);

        for (ContentBlock block : finalResponse.content()) {
            block.text().ifPresent(text -> log.info(text.text()));
        }
    }
}
