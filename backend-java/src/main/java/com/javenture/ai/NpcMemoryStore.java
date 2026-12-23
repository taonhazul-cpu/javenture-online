package com.javenture.ai;

/**
 * Abstraction for storing and retrieving per-player NPC memory (backed by Redis in production).
 */
public interface NpcMemoryStore {

    NpcMemory load(String npcId, String playerId);

    void save(String npcId, String playerId, NpcMemory memory);
}
