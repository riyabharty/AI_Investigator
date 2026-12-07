package org.example.model;

import java.util.Map;

public record AgentStepDecision(
        String action, // CALL_TOOL | UPDATE_HYPOTHESIS | CONCLUDE
        String reasoning,
        String toolName,
        Map<String, String> toolArgs,
        Hypothesis hypothesisUpdate,
        String finalReport
) {}
