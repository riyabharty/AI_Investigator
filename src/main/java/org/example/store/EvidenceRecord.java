package org.example.store;

public record EvidenceRecord(
        String id,
        String toolName,
        int collectedAtEpoch,
        String summary,
        String rawPayload
) {}
