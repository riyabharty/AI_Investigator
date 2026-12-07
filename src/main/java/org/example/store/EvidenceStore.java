package org.example.store;

import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class EvidenceStore {

    private final ConcurrentHashMap<String, EvidenceRecord> store = new ConcurrentHashMap<>();
    private final AtomicInteger counter = new AtomicInteger(1);

    public EvidenceRecord save(String toolName, int epoch, String summary, String rawPayload) {
        String id = String.format("ev_%02d", counter.getAndIncrement());
        EvidenceRecord record = new EvidenceRecord(id, toolName, epoch, summary, rawPayload);
        store.put(id, record);
        return record;
    }

    public Optional<EvidenceRecord> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    public void clear() {
        store.clear();
        counter.set(1);
    }
}