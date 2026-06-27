package org.example.model;


import org.example.tools.AgentTool;

import java.util.List;

/**
 * Describes a subagent *role* the coordinator can delegate to — not a live
 * instance. Think of this as a job description: a name, the system prompt
 * that gives it its persona/scope, and the tools it's permitted to use.
 * <p>
 * Critically, a SubagentSpec carries NO conversation state. Each time the
 * coordinator delegates a task to this role, the SubagentRunner starts a
 * brand-new conversation from scratch — the subagent never automatically
 * inherits the coordinator's message history. This is the "isolated
 * context" property called out in the task brief: subagents see only what
 * the coordinator explicitly hands them in the task description, nothing
 * more.
 */
public record SubagentSpec(String name, String systemPrompt, List<AgentTool> tools) {

    public SubagentSpec(String name, String systemPrompt, List<AgentTool> tools) {
        this.name = name;
        this.systemPrompt = systemPrompt;
        this.tools = List.copyOf(tools);
    }
}
