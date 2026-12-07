package org.example.model;

public record EvidenceSummary(
        String id,
        String toolName,
        int collectedAtEpoch,
        String summary,
        boolean isStale
) {}
