package org.example.tools;

import org.example.model.EvidenceSummary;
import org.example.store.EvidenceRecord;
import org.example.store.EvidenceStore;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ToolExecutor {

    private final EvidenceStore evidenceStore;
    private final Set<String> executedCallHashes = ConcurrentHashMap.newKeySet();

    public ToolExecutor(EvidenceStore evidenceStore) {
        this.evidenceStore = evidenceStore;
    }

    public void reset() {
        executedCallHashes.clear();
        evidenceStore.clear();
    }

    public ToolExecutionResult execute(String toolName, Map<String, String> rawArgs, int epoch) {
        Map<String, String> normalizedArgs = rawArgs == null ? Map.of() : new TreeMap<>(rawArgs);
        String fingerprint = hashCall(toolName, normalizedArgs, epoch);

        if (!executedCallHashes.add(fingerprint)) {
            String blockedJson = """
                {"status":"DUPLICATE_CALL_BLOCKED","tool":"%s","epoch":%d,"hint":"Identical tool call already executed in current epoch. Use existing evidence or test a new hypothesis."}
                """.formatted(toolName, epoch).trim();
            return new ToolExecutionResult(true, blockedJson, null);
        }

        return switch (toolName) {
            case "get_deployments" -> {
                String summary = "payment-service v2.4.1 deployed 10m ago: includes CVE-2026-119 security fix + HTTP client retry policy changed from 0 to 3.";
                String raw = """
                    {"service":"payment-service","version":"2.4.1","deployedMinutesAgo":10,"changes":["Upgrade netty-codec for CVE-2026-119","payment.gateway.max-retries: 0 -> 3","payment.gateway.retry-backoff-ms: 100"]}
                    """;
                EvidenceRecord rec = evidenceStore.save(toolName, epoch, summary, raw);
                yield new ToolExecutionResult(false, "Stored as " + rec.id() + ": " + summary, toSummary(rec, epoch));
            }
            case "get_db_metrics" -> {
                String summary = "DB queries per payment increased from 2 to 8, but SQL statements and DB execution latency (15ms) are identical to baseline.";
                String raw = """
                    {"queriesPerTx":{"before":2,"after":8},"avgQueryExecutionMs":{"before":15.1,"after":15.3},"slowQueries":0,"connectionPoolActive":"12/50"}
                    """;
                EvidenceRecord rec = evidenceStore.save(toolName, epoch, summary, raw);
                yield new ToolExecutionResult(false, "Stored as " + rec.id() + ": " + summary, toSummary(rec, epoch));
            }
            case "get_traces" -> {
                String summary = "p99 request latency jumped from 150ms to 1200ms; 850ms is spent waiting in queue for an HTTP worker thread.";
                String raw = """
                    {"p50Ms":410,"p95Ms":980,"p99Ms":1200,"baselineP99Ms":150,"spanBreakdown":{"threadQueueWaitMs":850,"dbTotalMs":120,"gatewayCallMs":200,"otherMs":30}}
                    """;
                EvidenceRecord rec = evidenceStore.save(toolName, epoch, summary, raw);
                yield new ToolExecutionResult(false, "Stored as " + rec.id() + ": " + summary, toSummary(rec, epoch));
            }
            case "get_thread_dump" -> {
                String summary = "Thread pool saturated (80/80 active): 75 threads blocked in WAITING/TIMED_WAITING on PaymentGatewayClient; downstream gateway latency unchanged at 200ms.";
                String raw = """
                    {"poolName":"http-nio-8080-exec","maxThreads":80,"activeThreads":80,"blockedOnPaymentGatewayClient":75,"downstreamGatewayLatencyMs":200,"rejectedRequestsLast5m":1420}
                    """;
                EvidenceRecord rec = evidenceStore.save(toolName, epoch, summary, raw);
                yield new ToolExecutionResult(false, "Stored as " + rec.id() + ": " + summary, toSummary(rec, epoch));
            }
            case "query_evidence" -> {
                String targetId = normalizedArgs.getOrDefault("evidenceId", "");
                yield evidenceStore.findById(targetId)
                    .map(rec -> new ToolExecutionResult(false, "Raw payload for " + targetId + ": " + rec.rawPayload(), null))
                    .orElseGet(() -> new ToolExecutionResult(true, "Evidence ID not found: " + targetId, null));
            }
            default -> new ToolExecutionResult(true, "Unknown tool: " + toolName, null);
        };
    }

    private EvidenceSummary toSummary(EvidenceRecord rec, int currentEpoch) {
        return new EvidenceSummary(
            rec.id(),
            rec.toolName(),
            rec.collectedAtEpoch(),
            rec.summary(),
            rec.collectedAtEpoch() < currentEpoch
        );
    }

    private String hashCall(String toolName, Map<String, String> sortedArgs, int epoch) {
        try {
            String canonical = toolName + "|" + sortedArgs + "|" + epoch;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to hash tool call", e);
        }
    }
}