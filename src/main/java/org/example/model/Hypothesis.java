package org.example.model;

import java.util.List;

public record Hypothesis(
        String id,
        String claim,
        String reasoning,
        List<String> supportingEvidenceIds,
        List<String> contradictingEvidenceIds,
        String rejectionReason
) {
    public boolean isRejected() {
        return rejectionReason != null && !rejectionReason.isBlank();
    }
}
