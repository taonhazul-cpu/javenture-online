package com.javenture.world;

import com.javenture.model.PlayerState;
import io.netty.channel.DefaultChannelId;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GameWorldTest {

    @Test
    void twoPlayersAuthenticateAndMoveIndependently() {
        GameWorld world = new GameWorld();
        EmbeddedChannel ch1 = new EmbeddedChannel(DefaultChannelId.newInstance());
        EmbeddedChannel ch2 = new EmbeddedChannel(DefaultChannelId.newInstance());

        PlayerState p1 = world.authenticatePlayer(ch1, "alice", "Bladeborn");
        PlayerState p2 = world.authenticatePlayer(ch2, "bob", "Arcanist");

        assertEquals(2, world.getPlayerCount());
        assertEquals(GameWorld.SPAWN_X, p1.snapshot().x(), 1e-6);
        assertEquals(GameWorld.SPAWN_Y, p1.snapshot().y(), 1e-6);

        // Alice moves right, Bob moves down
        world.updateMoveInput(ch1.id(), 1.0, 0.0, "right", false, 1L);
        world.updateMoveInput(ch2.id(), 0.0, 1.0, "down", false, 1L);

        List<PlayerState.Snapshot> snapshots = world.tick(0.5);
        assertEquals(2, snapshots.size());

        PlayerState.Snapshot aliceSnap = snapshots.stream()
                .filter(s -> s.name().equals("alice")).findFirst().orElseThrow();
        PlayerState.Snapshot bobSnap = snapshots.stream()
                .filter(s -> s.name().equals("bob")).findFirst().orElseThrow();

        // Bladeborn spd = 80 + 5*1.5 = 87.5 -> in 0.5s moves +43.75 px on X
        assertEquals(GameWorld.SPAWN_X + 43.75, aliceSnap.x(), 1e-4);
        assertEquals(GameWorld.SPAWN_Y, aliceSnap.y(), 1e-4);
        assertEquals("MOVING", aliceSnap.state());

        // Arcanist spd = 80 + 4*1.5 = 86.0 -> in 0.5s moves +43.0 px on Y
        assertEquals(GameWorld.SPAWN_X, bobSnap.x(), 1e-4);
        assertEquals(GameWorld.SPAWN_Y + 43.0, bobSnap.y(), 1e-4);
        assertEquals("MOVING", bobSnap.state());

        world.removePlayer(ch1.id());
        assertEquals(1, world.getPlayerCount());
    }

    @Test
    void oversizedMoveVectorIsNormalizedToPreventSpeedHack() {
        GameWorld world = new GameWorld();
        EmbeddedChannel ch = new EmbeddedChannel();
        PlayerState p = world.authenticatePlayer(ch, "cheater", "Bladeborn");

        world.updateMoveInput(ch.id(), 100.0, 0.0, "right", false, 1L);
        world.tick(1.0);

        // Should move at most spd * 1.0 = 87.5 px
        assertEquals(GameWorld.SPAWN_X + 87.5, p.snapshot().x(), 1e-4);
    }
}
