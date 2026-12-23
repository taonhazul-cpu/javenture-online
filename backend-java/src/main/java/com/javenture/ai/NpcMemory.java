package com.javenture.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent memory of an NPC's attitude and recent dialogue history with a specific player.
 */
public record NpcMemory(
        String mood,
        int trustScore,
        List<ChatTurn> history
) {
    public static final int MIN_TRUST = -100;
    public static final int MAX_TRUST = 100;
    public static final int DEFAULT_MAX_TURNS = 10;

    public static NpcMemory initial() {
        return new NpcMemory("NEUTRAL", 0, List.of());
    }

    public NpcMemory withInteraction(String newMood, int trustDelta, String playerMessage, String npcReply) {
        int updatedTrust = Math.max(MIN_TRUST, Math.min(MAX_TRUST, this.trustScore + trustDelta));
        String resolvedMood = (newMood == null || newMood.isBlank()) ? this.mood : newMood.toUpperCase();

        List<ChatTurn> updatedHistory = new ArrayList<>(this.history);
        updatedHistory.add(new ChatTurn(playerMessage, npcReply, System.currentTimeMillis()));
        if (updatedHistory.size() > DEFAULT_MAX_TURNS) {
            updatedHistory = updatedHistory.subList(updatedHistory.size() - DEFAULT_MAX_TURNS, updatedHistory.size());
        }
        return new NpcMemory(resolvedMood, updatedTrust, List.copyOf(updatedHistory));
    }

    public record ChatTurn(String playerMessage, String npcReply, long timestampMs) {
    }
}
