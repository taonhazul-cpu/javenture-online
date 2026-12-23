package com.javenture.world;

import com.fasterxml.jackson.databind.JsonNode;
import com.javenture.ai.CombatDeathLogger;
import com.javenture.model.MonsterState;
import com.javenture.model.PlayerState;
import com.javenture.protocol.PacketCodec;
import io.netty.channel.DefaultChannelId;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class MonsterAndCombatTest {

    @Test
    void playerAttackDamagesMonsterAndLogsDeath(@TempDir Path tempDir) throws Exception {
        GameWorld world = new GameWorld();
        Path logFile = tempDir.resolve("combat_deaths.jsonl");

        try (var vthreads = Executors.newVirtualThreadPerTaskExecutor()) {
            world.setDeathLogger(new CombatDeathLogger(logFile, vthreads));
            EmbeddedChannel ch = new EmbeddedChannel(DefaultChannelId.newInstance());
            world.authenticatePlayer(ch, "hero01", "Arcanist");

            // Arcanist has ranged range (160 px), slime m_201 is at (240, 144), dist ~81.6 px
            boolean hit = world.handleAttack(ch.id(), "fireball", "m_201");
            assertTrue(hit, "Arcanist should hit m_201 within ranged distance");

            TextWebSocketFrame frame = ch.readOutbound();
            assertNotNull(frame);
            JsonNode combatEvent = PacketCodec.decode(frame.text());
            assertEquals("S2C_COMBAT_EVENT", combatEvent.path("type").asText());
            assertTrue(combatEvent.path("payload").path("damage").asInt() > 0);
            frame.release();

            // Attack until m_201 dies (45 HP)
            for (int i = 0; i < 6; i++) {
                world.handleAttack(ch.id(), "fireball", "m_201");
            }

            boolean sawDeathEvent = false;
            TextWebSocketFrame out;
            while ((out = ch.readOutbound()) != null) {
                JsonNode node = PacketCodec.decode(out.text());
                if ("S2C_ENTITY_DEATH".equals(node.path("type").asText())) {
                    sawDeathEvent = true;
                    assertEquals("m_201", node.path("payload").path("entityId").asText());
                    assertEquals("LOGGED_RANGED_KITE_DEATH", node.path("payload").path("learningTag").asText());
                }
                out.release();
            }
            assertTrue(sawDeathEvent, "Should broadcast S2C_ENTITY_DEATH when monster HP reaches 0");
        }

        assertTrue(Files.exists(logFile), "CombatDeathLogger should write death telemetry JSONL");
        String content = Files.readString(logFile);
        assertTrue(content.contains("slime_green"));
        assertTrue(content.contains("RANGED"));
    }

    @Test
    void monsterUtilityAiFlanksOrRetreatsBasedOnWeights() {
        MonsterState.UtilityWeights flankerWeights = new MonsterState.UtilityWeights(0.2, 1.5, 0.8, 0.2, 0.5, 0.1);
        MonsterState goblin = new MonsterState("m_test", "goblin_scout", 220.0, 128.0, 100, 10, 5, 50.0, 2, flankerWeights);

        PlayerState.Snapshot player = new PlayerState("p_1", "hero", "Bladeborn", 160.0, 128.0).snapshot();
        goblin.stepAi(0.2, List.of(player));

        assertEquals("FLANKING", goblin.snapshot().aiState());

        // Drop HP below 25% with high retreat weight -> RETREATING
        goblin.updateWeights(new MonsterState.UtilityWeights(0.2, 0.2, 0.2, 0.1, 0.2, 1.8), 3);
        goblin.takeDamage(80);
        goblin.stepAi(0.2, List.of(player));

        assertEquals("RETREATING", goblin.snapshot().aiState());
    }
}
