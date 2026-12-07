package org.example.api;

import org.example.orchestrator.InvestigationOrchestrator;
import org.example.orchestrator.InvestigationOrchestrator.InvestigationRunResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/investigate")
public class InvestigationController {

    private final InvestigationOrchestrator orchestrator;

    public InvestigationController(InvestigationOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @PostMapping("/demo")
    public InvestigationRunResponse runDemo() {
        return orchestrator.runDemoInvestigation();
    }
}