package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.Model;
import org.example.agent.AgentRunner;
import org.example.tools.CalculateTool;
import org.example.tools.GetWeatherTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Demo entry point. Reads ANTHROPIC_API_KEY from the environment
 * (AnthropicOkHttpClient.fromEnv()) and runs a single user request through
 * the agentic loop, printing the final assistant text.
 * <p>
 * Run with:
 * export ANTHROPIC_API_KEY=sk-ant-...
 * mvn package
 * java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.AgentMain "What's the weather in Tokyo, and what's 23 * 17?"
 */
public final class AgentMain {

    private static final Logger log = LoggerFactory.getLogger(AgentMain.class);

    private AgentMain() {
    }

    static void main(String[] args) {
        String userMessage = args.length > 0
                ? String.join(" ", args)
                : "What's the weather in Tokyo, and also what's (45 + 15) / 4?";

        AnthropicClient client = AnthropicOkHttpClient.fromEnv();

        AgentRunner runner = new AgentRunner(
                client,
                Model.CLAUDE_HAIKU_4_5,
                "You are a helpful assistant. Use the available tools whenever they " +
                        "would help answer the user's question accurately. After you have " +
                        "the information you need, give a clear, direct final answer."
        )
                .registerTool(new GetWeatherTool())
                .registerTool(new CalculateTool());

        Message finalResponse = runner.run(userMessage);

        if (log.isInfoEnabled()) {
            log.info("\n=== Final response (stop_reason={}) ===",
                    finalResponse.stopReason().map(Object::toString).orElse("none"));
        }

        for (ContentBlock block : finalResponse.content()) {
            block.text().ifPresent(text -> {
                if (log.isInfoEnabled()) {
                    log.info(text.text());
                }
            });
        }
    }
}
