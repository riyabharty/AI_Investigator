package org.example.llm;

import org.example.model.AgentStepDecision;

public interface LlmClient {
    AgentStepDecision decideNextStep(String prompt, int stepNumber);
}