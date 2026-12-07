package org.example.orchestrator;

import org.example.context.ContextAssembler;
import org.example.llm.LlmClient;
import org.example.model.AgentStepDecision;
import org.example.model.EvidenceSummary;
import org.example.model.Hypothesis;
import org.example.model.IncidentState;
import org.example.model.InvestigationTraceStep;
import org.example.tools.ToolExecutionResult;
import org.example.tools.ToolExecutor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class InvestigationOrchestrator {

    private static final int MAX_STEPS = 8;

    private final ContextAssembler contextAssembler;
    private final LlmClient llmClient;
    private final ToolExecutor toolExecutor;

    public InvestigationOrchestrator(ContextAssembler contextAssembler, LlmClient llmClient, ToolExecutor toolExecutor) {
        this.contextAssembler = contextAssembler;
        this.llmClient = llmClient;
        this.toolExecutor = toolExecutor;
    }

    public InvestigationRunResponse runDemoInvestigation() {
        toolExecutor.reset();

        IncidentState state = new IncidentState(
            "INC-2026-884",
            "INVESTIGATING",
            1,
            "Payment failures increased by 35% and p99 latency jumped to 1200ms (baseline 150ms) on payment-service.",
            new ArrayList<>(),
            new ArrayList<>(),
            new LinkedHashMap<>()
        );

        List<InvestigationTraceStep> trace = new ArrayList<>();
        String lastFeedback = null;
        String finalReport = null;

        for (int step = 1; step <= MAX_STEPS; step++) {
            String prompt = contextAssembler.assemblePrompt(state, step, MAX_STEPS, lastFeedback);
            AgentStepDecision decision = llmClient.decideNextStep(prompt, step);
            String toolResultMsg = null;

            switch (decision.action()) {
                case "CALL_TOOL" -> {
                    ToolExecutionResult res = toolExecutor.execute(decision.toolName(), decision.toolArgs(), state.epoch());
                    toolResultMsg = res.message();
                    lastFeedback = toolResultMsg;
                    if (res.newEvidenceSummary() != null) {
                        Map<String, EvidenceSummary> updatedEvidence = new LinkedHashMap<>(state.collectedEvidenceSummaries());
                        updatedEvidence.put(res.newEvidenceSummary().id(), res.newEvidenceSummary());
                        state = new IncidentState(
                            state.incidentId(), state.status(), state.epoch(), state.symptoms(),
                            state.activeHypotheses(), state.rejectedHypotheses(), updatedEvidence
                        );
                    }
                }
                case "UPDATE_HYPOTHESIS" -> {
                    if (decision.hypothesisUpdate() != null) {
                        state = applyHypothesisUpdate(state, decision.hypothesisUpdate());
                    }
                    lastFeedback = "Hypothesis state updated.";
                }
                case "CONCLUDE" -> {
                    finalReport = decision.finalReport();
                    state = new IncidentState(
                        state.incidentId(), "CONCLUDED", state.epoch(), state.symptoms(),
                        state.activeHypotheses(), state.rejectedHypotheses(), state.collectedEvidenceSummaries()
                    );
                    trace.add(new InvestigationTraceStep(step, prompt.length(), decision, null));
                    return new InvestigationRunResponse(state, finalReport, trace);
                }
                default -> lastFeedback = "Invalid action '" + decision.action() + "'. Must be CALL_TOOL, UPDATE_HYPOTHESIS, or CONCLUDE.";
            }

            trace.add(new InvestigationTraceStep(step, prompt.length(), decision, toolResultMsg));
        }

        state = new IncidentState(
            state.incidentId(), "ESCALATED", state.epoch(), state.symptoms(),
            state.activeHypotheses(), state.rejectedHypotheses(), state.collectedEvidenceSummaries()
        );
        return new InvestigationRunResponse(state, "Max step budget (" + MAX_STEPS + ") reached without conclusion. Escalating to on-call engineer.", trace);
    }

    private IncidentState applyHypothesisUpdate(IncidentState state, Hypothesis update) {
        List<Hypothesis> active = new ArrayList<>(state.activeHypotheses());
        List<Hypothesis> rejected = new ArrayList<>(state.rejectedHypotheses());

        active.removeIf(h -> h.id().equals(update.id()));
        rejected.removeIf(h -> h.id().equals(update.id()));

        if (update.isRejected()) {
            rejected.add(update);
        } else {
            active.add(update);
        }

        return new IncidentState(
            state.incidentId(), state.status(), state.epoch(), state.symptoms(),
            active, rejected, state.collectedEvidenceSummaries()
        );
    }

    public record InvestigationRunResponse(
        IncidentState finalState,
        String finalReport,
        List<InvestigationTraceStep> executionTrace
    ) {}
}