package com.javenture.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Non-blocking NPC cognitive service:
 * 1. Loads per-player NPC memory & attitude from Redis on a Virtual Thread.
 * 2. Builds a persona + memory prompt and calls Gemini API asynchronously.
 * 3. Updates trustScore, mood, and dialogue history back into Redis.
 */
public class NpcBrainService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Map<String, String> NPC_PERSONAS = Map.of(
            "elder_rowan", "Elder Rowan: Trưởng làng Oakhaven trầm ổn, am hiểu truyền thuyết về Lõi Cộng Hưởng.",
            "blacksmith_kael", "Blacksmith Kael: Thợ rèn nóng tính nhưng trọng nghĩa, nhớ rất kỹ ai giúp hay xúc phạm mình."
    );

    private final NpcMemoryStore memoryStore;
    private final GeminiClient geminiClient;
    private final ExecutorService virtualExecutor;

    public NpcBrainService(NpcMemoryStore memoryStore, GeminiClient geminiClient, ExecutorService virtualExecutor) {
        this.memoryStore = memoryStore;
        this.geminiClient = geminiClient;
        this.virtualExecutor = virtualExecutor;
    }

    /**
     * Processes a player chat message asynchronously without blocking the caller thread.
     */
    public CompletableFuture<NpcReply> chatAsync(String npcId, String playerId, String playerMessage) {
        return CompletableFuture.supplyAsync(() -> memoryStore.load(npcId, playerId), virtualExecutor)
                .thenCompose(memory -> {
                    String prompt = buildPrompt(npcId, playerId, playerMessage, memory);
                    return geminiClient.generateContentAsync(prompt)
                            .thenApplyAsync(rawJson -> parseAndPersist(npcId, playerId, playerMessage, memory, rawJson),
                                    virtualExecutor);
                });
    }

    String buildPrompt(String npcId, String playerId, String playerMessage, NpcMemory memory) {
        String persona = NPC_PERSONAS.getOrDefault(npcId, "Cư dân làng Oakhaven trong thế giới 16-bit Aetheria.");
        StringBuilder sb = new StringBuilder();
        sb.append("Vai trò NPC: ").append(persona).append("\n");
        sb.append("Người chơi: ").append(playerId)
                .append(" | Tâm trạng hiện tại với người này: ").append(memory.mood())
                .append(" | Độ tin cậy (trustScore -100..100): ").append(memory.trustScore()).append("\n");

        if (!memory.history().isEmpty()) {
            sb.append("Lịch sử trò chuyện gần đây:\n");
            for (NpcMemory.ChatTurn turn : memory.history()) {
                sb.append("- Player: ").append(turn.playerMessage()).append("\n");
                sb.append("  NPC: ").append(turn.npcReply()).append("\n");
            }
        }

        sb.append("Lời nói mới của người chơi: \"").append(playerMessage).append("\"\n");
        sb.append("Hãy trả lời đúng tính cách và thái độ hiện tại dưới dạng JSON thuần: ")
                .append("{\"replyText\":\"...\",\"mood\":\"FRIENDLY|NEUTRAL|SUSPICIOUS|ANGRY|EXCITED\",\"trustDelta\":-5..10}");
        return sb.toString();
    }

    private NpcReply parseAndPersist(
            String npcId,
            String playerId,
            String playerMessage,
            NpcMemory previousMemory,
            String rawResponse
    ) {
        String replyText = rawResponse;
        String mood = previousMemory.mood();
        int trustDelta = 0;

        try {
            JsonNode node = MAPPER.readTree(rawResponse);
            if (node.isObject()) {
                replyText = node.path("replyText").asText(rawResponse);
                mood = node.path("mood").asText(previousMemory.mood());
                trustDelta = Math.max(-20, Math.min(20, node.path("trustDelta").asInt(0)));
            }
        } catch (Exception ignored) {
            // Fallback: keep rawResponse as plain replyText
        }

        NpcMemory updated = previousMemory.withInteraction(mood, trustDelta, playerMessage, replyText);
        memoryStore.save(npcId, playerId, updated);
        return new NpcReply(npcId, replyText, updated.mood(), trustDelta, updated.trustScore());
    }

    public record NpcReply(
            String npcId,
            String replyText,
            String mood,
            int trustDelta,
            int newTrustScore
    ) {
    }
}
