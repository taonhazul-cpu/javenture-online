package com.javenture.db;

import java.util.Map;
import java.util.Optional;

/**
 * Persistence abstraction for player progression, stats, and inventory.
 */
public interface PlayerRepository {

    Optional<PlayerRecord> findByUsername(String username);

    void save(PlayerRecord record);

    record PlayerRecord(
            String username,
            String classId,
            int level,
            int exp,
            double x,
            double y,
            int hp,
            Map<String, Integer> inventory
    ) {
    }
}
