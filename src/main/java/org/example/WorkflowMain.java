package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.Model;
import org.example.workflow.AgentRunner;
import org.example.workflow.ToolGate;
import org.example.workflow.ToolInterceptor;
import org.example.model.WorkflowState;

import static org.example.model.StringConstants.*;
import org.example.tools.GetCustomerTool;
import org.example.tools.HandoffToHumanTool;
import org.example.tools.ProcessRefundTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Demo for the workflow enforcement + structured handoff layer.
 *
 * <p>Wires:
 * <ul>
 *   <li>{@link WorkflowState} — facts written only by trusted tool code.</li>
 *   <li>{@link ToolInterceptor} with a {@link ToolGate} blocking
 *       {@code process_refund} until {@code customer_verified} is set.</li>
 *   <li>{@link GetCustomerTool}, {@link ProcessRefundTool},
 *       {@link HandoffToHumanTool}.</li>
 * </ul>
 *
 * <p>Run with:
 * <pre>
 *   export ANTHROPIC_API_KEY=sk-ant-...
 *   mvn package
 *   java -cp target/agentic_loops-1.0-SNAPSHOT.jar org.example.WorkflowMain \
 *       "I'm customer CUST-12345 and I was double-charged $40. Please refund me."
 * </pre>
 */
public final class WorkflowMain {

    private static final Logger log = LoggerFactory.getLogger(WorkflowMain.class);

    private static final String SYSTEM_PROMPT =
            "You are a customer-support agent. You have three tools: get_customer " +
                    "(verify a customer by ID), process_refund (issue a refund to a verified " +
                    "customer), and handoff_to_human (escalate to a human reviewer with a " +
                    "structured, fully-attributed brief). " +
                    "Always verify the customer with get_customer before any financial " +
                    "operation. If the customer cannot be verified, do not issue a refund — " +
                    "ask the user for a valid ID or escalate via handoff_to_human. " +
                    "When you escalate, every supporting_evidence item must carry its source.";

    private WorkflowMain() {
    }

    static void main(String[] args) {
        String userMessage = args.length > 0
                ? String.join(" ", args)
                : "I'm customer CUST-12345 and I was double-charged $40. Please refund me.";

        AnthropicClient client = AnthropicOkHttpClient.fromEnv();

        WorkflowState state = new WorkflowState();

        ToolInterceptor enforcer = new ToolInterceptor(state)
                .addGate(new ToolGate(
                        PROCESS_REFUND,
                        CUSTOMER_VERIFIED,
                        PROCESS_REFUND + " blocked: customer is not yet verified. " +
                                "Call " + GET_CUSTOMER + " with the user's customer_id first; " +
                                "only then retry " + PROCESS_REFUND + "."
                ));

        AgentRunner runner = new AgentRunner(client, Model.CLAUDE_HAIKU_4_5, SYSTEM_PROMPT)
                .setToolInterceptor(enforcer)
                .registerTool(new GetCustomerTool(state))
                .registerTool(new ProcessRefundTool(state))
                .registerTool(new HandoffToHumanTool());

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
