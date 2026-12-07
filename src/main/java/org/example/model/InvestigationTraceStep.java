package org.example.model;

public record InvestigationTraceStep(
        int stepNumber,
        int promptCharLength,
        AgentStepDecision decision,
        String toolExecutionResult
) {}
