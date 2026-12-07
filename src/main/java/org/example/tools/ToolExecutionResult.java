package org.example.tools;

import org.example.model.EvidenceSummary;

public record ToolExecutionResult(
    boolean blocked,
    String message,
    EvidenceSummary newEvidenceSummary
) {}