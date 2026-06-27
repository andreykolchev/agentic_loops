package org.example.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.Model;
import com.anthropic.models.messages.StopReason;
import org.example.model.SubagentResult;
import org.example.model.SubagentSpec;

/**
 * Executes one subagent task to completion.
 * <p>
 * The defining property here: every call to {@link #run} builds a brand new
 * {@link AgentRunner} with its own empty conversation list. There is no
 * shared MessageParam list, no reference back to the coordinator's history,
 * and no implicit memory between separate calls to the same role. If the
 * coordinator calls "research_subagent" three times for three different
 * sub-questions, that's three completely independent conversations that
 * happen to share a system prompt and tool set — not one subagent
 * "remembering" the prior two calls.
 * <p>
 * This mirrors how Anthropic's own multi-agent research system isolates
 * subagent context: each subagent gets a self-contained task description
 * and returns a condensed result, rather than streaming its full
 * exploration trajectory back to the coordinator.
 */
public final class SubagentRunner {

    private final AnthropicClient client;
    private final Model model;

    public SubagentRunner(AnthropicClient client, Model model) {
        this.client = client;
        this.model = model;
    }

    /**
     * Runs the given role on the given task description in total isolation.
     *
     * @param spec            the subagent role (system prompt + tools)
     * @param taskDescription a SELF-CONTAINED description of what this
     *                        subagent should do. Because the subagent has no access to the
     *                        coordinator's conversation, every piece of context the
     *                        subagent needs (background, constraints, expected output
     *                        shape) must be included here explicitly. This is the most
     *                        common failure mode in coordinator-subagent systems: assuming
     *                        the subagent "knows" something from earlier in the
     *                        coordinator's conversation when it actually starts from zero.
     * @return the subagent's final text response, to be aggregated by the coordinator
     */
    public SubagentResult run(SubagentSpec spec, String taskDescription) {
        AgentRunner runner = new AgentRunner(client, model, spec.systemPrompt());
        for (var tool : spec.tools()) {
            runner.registerTool(tool);
        }

        try {
            Message finalMessage = runner.run(taskDescription);
            String text = finalMessage.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .reduce("", (a, b) -> a.isEmpty() ? b : a + "\n" + b);

            // Compare against the typed enum constant, not a stringified
            // form of it — same principle as the single-agent loop: rely on
            // the structured field, never on parsing/matching text.
            boolean completedNormally = finalMessage.stopReason()
                    .map(sr -> sr == StopReason.END_TURN)
                    .orElse(false);

            return new SubagentResult(spec.name(), text, completedNormally, null);
        } catch (Exception e) {
            // A failing subagent must not crash the coordinator. Surface the
            // failure as a result the coordinator can reason about (e.g.
            // retry, reassign, or proceed with partial coverage) rather than
            // propagating an exception up through the whole orchestration.
            return new SubagentResult(spec.name(), null, false, e.getMessage());
        }
    }
}
