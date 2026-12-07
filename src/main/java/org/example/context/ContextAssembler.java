package org.example.context;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.EvidenceSummary;
import org.example.model.Hypothesis;
import org.example.model.IncidentState;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class ContextAssembler {

    private final ObjectMapper objectMapper;

    public ContextAssembler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String assemblePrompt(IncidentState state, int currentStep, int maxSteps, String lastToolFeedback) {
        // 1. Collect ONLY evidence IDs referenced by active hypotheses (plus any unlinked newly gathered evidence)
        Set<String> activeEvidenceIds = new HashSet<>();
        Set<String> rejectedOnlyIds = new HashSet<>();

        for (Hypothesis h : state.rejectedHypotheses()) {
            if (h.supportingEvidenceIds() != null) rejectedOnlyIds.addAll(h.supportingEvidenceIds());
            if (h.contradictingEvidenceIds() != null) rejectedOnlyIds.addAll(h.contradictingEvidenceIds());
        }
        for (Hypothesis h : state.activeHypotheses()) {
            if (h.supportingEvidenceIds() != null) activeEvidenceIds.addAll(h.supportingEvidenceIds());
            if (h.contradictingEvidenceIds() != null) activeEvidenceIds.addAll(h.contradictingEvidenceIds());
        }

        // Keep evidence if it is linked to an active hypothesis OR hasn't been assigned to a rejected-only hypothesis yet
        Map<String, EvidenceSummary> scopedEvidence = new LinkedHashMap<>();
        for (Map.Entry<String, EvidenceSummary> entry : state.collectedEvidenceSummaries().entrySet()) {
            String evId = entry.getKey();
            if (activeEvidenceIds.contains(evId) || !rejectedOnlyIds.contains(evId)) {
                scopedEvidence.put(evId, entry.getValue());
            }
        }

        // Build a view of IncidentState containing only the scoped evidence summaries
        IncidentState scopedStateView = new IncidentState(
            state.incidentId(),
            state.status(),
            state.epoch(),
            state.symptoms(),
            state.activeHypotheses(),
            state.rejectedHypotheses(),
            scopedEvidence
        );

        try {
            String stateJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(scopedStateView);
            return """
                You are an AI Production Incident Investigator diagnosing a microservice outage.
                BUDGET: Step %d of %d. Prioritize rigorous evidence-based reasoning and bounded autonomy (never recommend blind full rollbacks if a targeted config revert preserves security fixes).

                AVAILABLE TOOLS:
                - get_deployments (args: {})
                - get_db_metrics (args: {})
                - get_traces (args: {})
                - get_thread_dump (args: {})
                - query_evidence (args: {"evidenceId": "ev_01"})

                RULES:
                1. Ground every hypothesis in evidence IDs (supportingEvidenceIds, contradictingEvidenceIds).
                2. Distinguish root cause from contributing mechanisms and immediate bottlenecks.
                3. Do not repeat tool calls already recorded in collectedEvidenceSummaries for the current epoch.
                4. Return ONLY valid JSON matching this exact schema:
                {
                  "action": "CALL_TOOL | UPDATE_HYPOTHESIS | CONCLUDE",
                  "reasoning": "step-by-step explanation",
                  "toolName": "nullable string when CALL_TOOL",
                  "toolArgs": {"key": "value"},
                  "hypothesisUpdate": {
                    "id": "H1",
                    "claim": "...",
                    "reasoning": "...",
                    "supportingEvidenceIds": ["ev_01"],
                    "contradictingEvidenceIds": [],
                    "rejectionReason": "null if active, or non-empty string to move to rejectedHypotheses"
                  },
                  "finalReport": "required when action is CONCLUDE"
                }

                CURRENT SCOPED INCIDENT STATE:
                %s

                LATEST OBSERVATION:
                %s
                """.formatted(currentStep, maxSteps, stateJson, lastToolFeedback == null ? "None (initial step)" : lastToolFeedback);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize IncidentState", e);
        }
    }
}