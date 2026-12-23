package com.javenture.world;

import com.fasterxml.jackson.databind.JsonNode;
import com.javenture.ai.MonsterWeightReloader;
import com.javenture.db.PlayerRepository;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

class ProgressionAndReloaderTest {

    @Test
    void playerPersistsExpLootAndRestoresOnReconnect() {
        InMemoryRepo repo = new InMemoryRepo();
        GameWorld world = new GameWorld();
        world.setPlayerRepository(repo);

        EmbeddedChannel ch1 = new EmbeddedChannel(DefaultChannelId.newInstance());
        PlayerState p = world.authenticatePlayer(ch1, "knight99", "Bladeborn");
        p.awardExpAndLoot(120, "goblin_ear"); // Level 1 -> Level 2 (100 exp needed), 20 exp left
        world.removePlayer(ch1.id());

        // Reconnect same username -> should restore level 2, exp 20, inventory {goblin_ear: 1}
        EmbeddedChannel ch2 = new EmbeddedChannel(DefaultChannelId.newInstance());
        PlayerState restored = world.authenticatePlayer(ch2, "knight99", "Bladeborn");
        PlayerState.Snapshot snap = restored.snapshot();
        assertEquals(2, snap.level());
        assertEquals(20, snap.exp());
        assertEquals(1, snap.inventory().get("goblin_ear"));
    }

    @Test
    void worldMapPreventsWalkingIntoObstacle() {
        // Obstacle NW is at x=[80..112], y=[48..80]
        assertTrue(WorldMap.collidesWithObstacle(96.0, 64.0));
        assertFalse(WorldMap.collidesWithObstacle(160.0, 128.0));
    }

    @Test
    void monsterCounterAttacksNearbyPlayer() throws Exception {
        GameWorld world = new GameWorld();
        EmbeddedChannel ch = new EmbeddedChannel(DefaultChannelId.newInstance());
        PlayerState p = world.authenticatePlayer(ch, "tank", "Bladeborn");
        // Move player right next to slime_green (240, 144)
        p.restoreFromRecord(new PlayerRepository.PlayerRecord("tank", "Bladeborn", 1, 0, 232.0, 144.0, p.snapshot().maxHp(), Map.of()));
        int initialHp = p.snapshot().hp();

        world.tickAndBroadcast(0.05);

        assertTrue(p.snapshot().hp() < initialHp, "Monster should counterattack player within 28px");
        boolean sawMonsterHit = false;
        TextWebSocketFrame out;
        while ((out = ch.readOutbound()) != null) {
            JsonNode node = PacketCodec.decode(out.text());
            if ("S2C_COMBAT_EVENT".equals(node.path("type").asText())
                    && "m_201".equals(node.path("payload").path("attackerId").asText())) {
                sawMonsterHit = true;
            }
            out.release();
        }
        assertTrue(sawMonsterHit, "Client should receive S2C_COMBAT_EVENT from monster attack");
    }

    @Test
    void monsterWeightReloaderUpdatesLiveMonsters(@TempDir Path tempDir) throws Exception {
        GameWorld world = new GameWorld();
        Path weightsFile = tempDir.resolve("monster_weights.json");
        Files.writeString(weightsFile, """
                {
                  "goblin_scout": {
                    "adaptationLevel": 7,
                    "weights": {
                      "wChase": 0.3,
                      "wFlank": 1.4,
                      "wDodgeProjectile": 1.2,
                      "wCallAlly": 0.5,
                      "wFocusLowHp": 0.9,
                      "wRetreat": 0.4
                    }
                  }
                }
                """);

        MonsterWeightReloader reloader = new MonsterWeightReloader(weightsFile, world);
        int updated = reloader.reloadNow();
        assertEquals(1, updated);

        MonsterState.Snapshot goblin = world.getMonsterSnapshots().stream()
                .filter(m -> "goblin_scout".equals(m.speciesId()))
                .findFirst()
                .orElseThrow();
        assertEquals(7, goblin.adaptationLevel());
    }

    private static class InMemoryRepo implements PlayerRepository {
        private final Map<String, PlayerRecord> store = new ConcurrentHashMap<>();

        @Override
        public Optional<PlayerRecord> findByUsername(String username) {
            return Optional.ofNullable(store.get(username));
        }

        @Override
        public void save(PlayerRecord record) {
            store.put(record.username(), record);
        }
    }
}
