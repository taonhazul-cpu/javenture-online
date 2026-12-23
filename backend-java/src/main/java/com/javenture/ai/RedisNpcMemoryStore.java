package com.javenture.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

/**
 * Redis-backed NpcMemoryStore using Jedis.
 * Key format: npc:memory:{npcId}:{playerId}
 */
public class RedisNpcMemoryStore implements NpcMemoryStore, AutoCloseable {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long DEFAULT_TTL_SECONDS = 7L * 24 * 3600; // 7 days

    private final JedisPool jedisPool;
    private final long ttlSeconds;

    public RedisNpcMemoryStore(String host, int port) {
        this(new JedisPool(host, port), DEFAULT_TTL_SECONDS);
    }

    public RedisNpcMemoryStore(JedisPool jedisPool, long ttlSeconds) {
        this.jedisPool = jedisPool;
        this.ttlSeconds = ttlSeconds;
    }

    @Override
    public NpcMemory load(String npcId, String playerId) {
        String key = buildKey(npcId, playerId);
        try (Jedis jedis = jedisPool.getResource()) {
            String raw = jedis.get(key);
            if (raw == null || raw.isBlank()) {
                return NpcMemory.initial();
            }
            return MAPPER.readValue(raw, NpcMemory.class);
        } catch (Exception e) {
            System.err.println("[RedisNpcMemoryStore] Failed to load memory for " + key + ": " + e.getMessage());
            return NpcMemory.initial();
        }
    }

    @Override
    public void save(String npcId, String playerId, NpcMemory memory) {
        String key = buildKey(npcId, playerId);
        try (Jedis jedis = jedisPool.getResource()) {
            String json = MAPPER.writeValueAsString(memory);
            jedis.setex(key, ttlSeconds, json);
        } catch (Exception e) {
            System.err.println("[RedisNpcMemoryStore] Failed to save memory for " + key + ": " + e.getMessage());
        }
    }

    public static String buildKey(String npcId, String playerId) {
        return "npc:memory:" + npcId + ":" + playerId;
    }

    @Override
    public void close() {
        jedisPool.close();
    }
}
