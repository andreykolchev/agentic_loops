package org.example.model;

/**
 * What a subagent hands back to the coordinator. Deliberately small: the
 * coordinator only sees this condensed result, never the subagent's full
 * tool-call trajectory or intermediate reasoning — that's what keeps the
 * coordinator's own context window from being flooded by every subagent's
 * internal exploration.
 */
public record SubagentResult(
        String subagentName,
        String output,
        boolean completedNormally,
        String errorMessage
) {
    public boolean isError() {
        return errorMessage != null;
    }
}
