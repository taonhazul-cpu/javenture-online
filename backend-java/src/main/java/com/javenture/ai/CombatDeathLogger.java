package com.javenture.ai;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;

/**
 * Asynchronously appends monster defeat telemetry to a JSONL file
 * so ai-pipeline/scripts/train_monster_ai.py can learn from defeats.
 */
public class CombatDeathLogger {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path logFile;
    private final ExecutorService virtualExecutor;

    public CombatDeathLogger(Path logFile, ExecutorService virtualExecutor) {
        this.logFile = logFile;
        this.virtualExecutor = virtualExecutor;
    }

    public void logDeathAsync(CombatDeathRecord record) {
        virtualExecutor.submit(() -> {
            try {
                Path parent = logFile.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                String line = MAPPER.writeValueAsString(record) + System.lineSeparator();
                Files.writeString(logFile, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception e) {
                System.err.println("[CombatDeathLogger] Failed to write log: " + e.getMessage());
            }
        });
    }

    public record CombatDeathRecord(
            String monsterId,
            String speciesId,
            String killerId,
            String causeOfDeath,
            double distanceAtDeath,
            int adaptationLevel,
            long timestampMs
    ) {
    }
}
