package com.javenture.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javenture.model.MonsterState;
import com.javenture.world.GameWorld;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;

/**
 * Hot-reloads Utility AI weights produced by ai-pipeline/scripts/train_monster_ai.py
 * into live MonsterState instances in GameWorld.
 */
public class MonsterWeightReloader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path weightsFile;
    private final GameWorld world;

    public MonsterWeightReloader(Path weightsFile, GameWorld world) {
        this.weightsFile = weightsFile;
        this.world = world;
    }

    /**
     * Reads monster_weights.json if present and applies updated weights to matching monsters.
     *
     * @return number of monster species updated
     */
    public int reloadNow() {
        if (!Files.exists(weightsFile)) {
            return 0;
        }
        try {
            JsonNode root = MAPPER.readTree(Files.readString(weightsFile));
            int updatedCount = 0;
            Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String speciesId = entry.getKey();
                JsonNode node = entry.getValue();
                int adaptationLevel = node.path("adaptationLevel").asInt(1);
                JsonNode w = node.path("weights");
                if (w.isObject()) {
                    MonsterState.UtilityWeights weights = new MonsterState.UtilityWeights(
                            w.path("wChase").asDouble(1.0),
                            w.path("wFlank").asDouble(0.2),
                            w.path("wDodgeProjectile").asDouble(0.1),
                            w.path("wCallAlly").asDouble(0.5),
                            w.path("wFocusLowHp").asDouble(0.2),
                            w.path("wRetreat").asDouble(0.1)
                    );
                    world.updateMonsterWeights(speciesId, weights, adaptationLevel);
                    updatedCount++;
                }
            }
            return updatedCount;
        } catch (Exception e) {
            System.err.println("[MonsterWeightReloader] Failed to reload weights: " + e.getMessage());
            return 0;
        }
    }
}
