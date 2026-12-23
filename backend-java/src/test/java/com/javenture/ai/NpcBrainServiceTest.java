package com.javenture.ai;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class NpcBrainServiceTest {

    @Test
    void npcRemembersAttitudeAndHistoryPerPlayer() throws Exception {
        InMemoryNpcStore store = new InMemoryNpcStore();
        AtomicReference<String> lastPrompt = new AtomicReference<>();

        GeminiClient fakeGemini = prompt -> {
            lastPrompt.set(prompt);
            if (prompt.contains("Hôm nay ông khỏe không?")) {
                return CompletableFuture.completedFuture(
                        "{\"replyText\":\"Chào người quen cũ!\",\"mood\":\"EXCITED\",\"trustDelta\":5}");
            }
            return CompletableFuture.completedFuture(
                    "{\"replyText\":\"Tốt lắm, ta sẽ nhớ ơn cậu!\",\"mood\":\"FRIENDLY\",\"trustDelta\":10}");
        };

        try (ExecutorService vthreads = Executors.newVirtualThreadPerTaskExecutor()) {
            NpcBrainService service = new NpcBrainService(store, fakeGemini, vthreads);

            // Turn 1 for player1
            NpcBrainService.NpcReply reply1 = service
                    .chatAsync("blacksmith_kael", "p_1", "Tôi mang quặng sắt về cho ông đây.")
                    .get(5, TimeUnit.SECONDS);

            assertEquals("FRIENDLY", reply1.mood());
            assertEquals(10, reply1.trustDelta());
            assertEquals(10, reply1.newTrustScore());

            // Turn 2 for player1: prompt must include prior attitude and history
            NpcBrainService.NpcReply reply2 = service
                    .chatAsync("blacksmith_kael", "p_1", "Hôm nay ông khỏe không?")
                    .get(5, TimeUnit.SECONDS);

            String prompt2 = lastPrompt.get();
            assertTrue(prompt2.contains("FRIENDLY"), "Prompt should include remembered mood");
            assertTrue(prompt2.contains("10"), "Prompt should include remembered trustScore");
            assertTrue(prompt2.contains("mang quặng sắt"), "Prompt should include prior chat history");
            assertEquals("EXCITED", reply2.mood());
            assertEquals(15, reply2.newTrustScore());

            // Player 2 has completely separate memory (starts NEUTRAL, trust 0)
            NpcMemory p2Mem = store.load("blacksmith_kael", "p_2");
            assertEquals("NEUTRAL", p2Mem.mood());
            assertEquals(0, p2Mem.trustScore());
        }
    }

    private static class InMemoryNpcStore implements NpcMemoryStore {
        private final Map<String, NpcMemory> data = new ConcurrentHashMap<>();

        @Override
        public NpcMemory load(String npcId, String playerId) {
            return data.getOrDefault(RedisNpcMemoryStore.buildKey(npcId, playerId), NpcMemory.initial());
        }

        @Override
        public void save(String npcId, String playerId, NpcMemory memory) {
            data.put(RedisNpcMemoryStore.buildKey(npcId, playerId), memory);
        }
    }
}
