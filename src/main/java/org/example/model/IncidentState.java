package org.example.model;

import java.util.List;
import java.util.Map;

public record IncidentState(
        String incidentId,
        String status, // INVESTIGATING, CONCLUDED, ESCALATED
        int epoch,
        String symptoms,
        List<Hypothesis> activeHypotheses,
        List<Hypothesis> rejectedHypotheses,
        Map<String, EvidenceSummary> collectedEvidenceSummaries
) {}
