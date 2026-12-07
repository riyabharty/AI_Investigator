package org.example.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.model.AgentStepDecision;
import org.example.model.Hypothesis;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
public class GeminiLlmClient implements LlmClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;

    public GeminiLlmClient(
        ObjectMapper objectMapper,
        @Value("${gemini.api.key:}") String apiKey,
        @Value("${gemini.model:gemini-2.5-flash}") String model
    ) {
        this.restClient = RestClient.builder()
            .baseUrl("https://generativelanguage.googleapis.com")
            .build();
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public AgentStepDecision decideNextStep(String prompt, int stepNumber) {
        if (apiKey == null || apiKey.isBlank()) {
            System.out.println("[LLM MODE] Running OFFLINE SCRIPTED FALLBACK (step " + stepNumber + ")");
            return scriptedFallback(stepNumber);
        }

        Map<String, Object> requestBody = Map.of(
            "contents", List.of(
                Map.of("parts", List.of(Map.of("text", prompt)))
            ),
            "generationConfig", Map.of(
                "responseMimeType", "application/json",
                "temperature", 0.1
            )
        );

        String rawResponse = restClient.post()
            .uri("/v1beta/models/{model}:generateContent?key={key}", model, apiKey)
            .contentType(MediaType.APPLICATION_JSON)
            .body(requestBody)
            .retrieve()
            .body(String.class);

        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            String jsonText = root.path("candidates").get(0)
                .path("content").path("parts").get(0)
                .path("text").asText();
            return objectMapper.readValue(jsonText, AgentStepDecision.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse Gemini structured response: " + rawResponse, e);
        }
    }

    // Offline deterministic fallback so Slice 1 is immediately runnable without an API key
    private AgentStepDecision scriptedFallback(int step) {
        return switch (step) {
            case 1 -> new AgentStepDecision("CALL_TOOL", "Check recent deployments correlated with incident onset.", "get_deployments", Map.of(), null, null);
            case 2 -> new AgentStepDecision("CALL_TOOL", "Check database metrics to see if query count or latency changed.", "get_db_metrics", Map.of(), null, null);
            case 3 -> new AgentStepDecision(
                "UPDATE_HYPOTHESIS",
                "DB execution time is unchanged at 15ms despite 8 queries/tx; rejecting DB bottleneck hypothesis.",
                null, null,
                new Hypothesis("H1", "Database slowdown from 8 queries/tx", "SQL and DB latency identical to baseline", List.of(), List.of("ev_02"), "DB execution time unchanged (15ms)"),
                null
            );
            case 4 -> new AgentStepDecision("CALL_TOOL", "Inspect distributed traces to locate where the 1200ms latency is spent.", "get_traces", Map.of(), null, null);
            case 5 -> new AgentStepDecision("CALL_TOOL", "Traces show 850ms thread queue wait; inspect thread dump.", "get_thread_dump", Map.of(), null, null);
            case 6 -> new AgentStepDecision(
                "UPDATE_HYPOTHESIS",
                "Retry policy change (0->3) increased thread occupancy on PaymentGatewayClient calls, saturating the 80-thread pool.",
                null, null,
                new Hypothesis("H2", "Retry policy change (0->3) caused thread pool saturation", "75/80 threads blocked on gateway calls while gateway latency stayed 200ms", List.of("ev_01", "ev_03", "ev_04"), List.of(), null),
                null
            );
            default -> new AgentStepDecision(
                "CONCLUDE",
                "All evidence converges on retry policy induced thread pool exhaustion.",
                null, null, null,
                "ROOT CAUSE CANDIDATE: HTTP retry policy changed from 0 to 3 in payment-service v2.4.1 (ev_01). " +
                "CONTRIBUTING MECHANISM: Increased thread occupancy during gateway calls (ev_04). " +
                "IMMEDIATE BOTTLENECK: HTTP worker thread pool saturation (80/80 active, 850ms queue wait in ev_03). " +
                "RECOMMENDATION: Do NOT perform a full rollback (v2.4.1 contains CVE-2026-119 security fix). Prepare a targeted PR reverting payment.gateway.max-retries from 3 back to 0 for human approval."
            );
        };
    }
}