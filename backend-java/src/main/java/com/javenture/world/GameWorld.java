package com.javenture.world;

import com.javenture.ai.CombatDeathLogger;
import com.javenture.db.PlayerRepository;
import com.javenture.model.MonsterState;
import com.javenture.model.NpcState;
import com.javenture.model.PlayerState;
import com.javenture.protocol.PacketCodec;
import io.netty.channel.Channel;
import io.netty.channel.ChannelId;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe game world managing players, Utility-AI monsters, NPCs, and combat.
 */
public class GameWorld {

    public static final String DEFAULT_MAP_ID = "oakhaven_village";
    public static final int TICK_RATE = 20;
    public static final double SPAWN_X = 160.0;
    public static final double SPAWN_Y = 128.0;
    private static final double MELEE_RANGE = 42.0;
    private static final double RANGED_RANGE = 160.0;

    private final Map<ChannelId, PlayerSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, MonsterState> monsters = new ConcurrentHashMap<>();
    private final List<NpcState> npcs = new ArrayList<>();
    private final AtomicInteger playerSeq = new AtomicInteger(1000);
    private CombatDeathLogger deathLogger;
    private PlayerRepository playerRepository;

    public GameWorld() {
        spawnInitialEntities();
    }

    public void setDeathLogger(CombatDeathLogger deathLogger) {
        this.deathLogger = deathLogger;
    }

    public void setPlayerRepository(PlayerRepository playerRepository) {
        this.playerRepository = playerRepository;
    }

    private void spawnInitialEntities() {
        monsters.put("m_201", new MonsterState(
                "m_201", "slime_green", 240.0, 144.0, 45, 6, 2, 35.0, 1,
                MonsterState.UtilityWeights.defaultFor("slime_green")));
        monsters.put("m_202", new MonsterState(
                "m_202", "goblin_scout", 300.0, 180.0, 90, 14, 5, 55.0, 2,
                MonsterState.UtilityWeights.defaultFor("goblin_scout")));

        npcs.add(new NpcState("elder_rowan", "Elder Rowan", 120.0, 96.0, "down", "NEUTRAL", "PATROLLING"));
        npcs.add(new NpcState("blacksmith_kael", "Blacksmith Kael", 192.0, 96.0, "down", "NEUTRAL", "FORGING"));
    }

    public PlayerState authenticatePlayer(Channel channel, String username, String classId) {
        String safeName = (username == null || username.isBlank()) ? "adventurer" : username.trim();
        String playerId = "p_" + playerSeq.incrementAndGet();
        PlayerState state = new PlayerState(playerId, safeName, classId, SPAWN_X, SPAWN_Y);
        if (playerRepository != null) {
            playerRepository.findByUsername(safeName).ifPresent(state::restoreFromRecord);
        }
        sessions.put(channel.id(), new PlayerSession(channel, state));
        return state;
    }

    public void updateMoveInput(ChannelId channelId, double dx, double dy, String facing, boolean sprint, long seq) {
        PlayerSession session = sessions.get(channelId);
        if (session != null) {
            session.state().applyMoveInput(dx, dy, facing, sprint, seq);
        }
    }

    public void removePlayer(ChannelId channelId) {
        PlayerSession removed = sessions.remove(channelId);
        if (removed != null && playerRepository != null) {
            playerRepository.save(removed.state().toRecord());
        }
    }

    public void updateMonsterWeights(String speciesId, MonsterState.UtilityWeights weights, int adaptationLevel) {
        for (MonsterState monster : monsters.values()) {
            if (speciesId.equals(monster.snapshot().speciesId())) {
                monster.updateWeights(weights, adaptationLevel);
            }
        }
    }

    public String getPlayerId(ChannelId channelId) {
        PlayerSession session = sessions.get(channelId);
        return session != null ? session.state().getId() : null;
    }

    public int getPlayerCount() {
        return sessions.size();
    }

    public List<PlayerState.Snapshot> getPlayerSnapshots() {
        List<PlayerState.Snapshot> snapshots = new ArrayList<>(sessions.size());
        for (PlayerSession session : sessions.values()) {
            snapshots.add(session.state().snapshot());
        }
        return snapshots;
    }

    public List<MonsterState.Snapshot> getMonsterSnapshots() {
        List<MonsterState.Snapshot> snapshots = new ArrayList<>(monsters.size());
        for (MonsterState m : monsters.values()) {
            snapshots.add(m.snapshot());
        }
        return snapshots;
    }

    public List<NpcState> getNpcs() {
        return List.copyOf(npcs);
    }

    /**
     * Handles C2S_ATTACK server-authoritatively, returning true if a target was hit.
     */
    public boolean handleAttack(ChannelId channelId, String skillId, String targetId) {
        PlayerSession attackerSession = sessions.get(channelId);
        if (attackerSession == null) {
            return false;
        }
        PlayerState.Snapshot attacker = attackerSession.state().snapshot();
        boolean isRanged = "Arcanist".equals(attacker.classId()) || "fireball".equals(skillId);
        double maxRange = isRanged ? RANGED_RANGE : MELEE_RANGE;

        MonsterState target = findAttackTarget(attacker, targetId, maxRange);
        if (target == null) {
            return false;
        }

        MonsterState.Snapshot mSnap = target.snapshot();
        double dist = Math.hypot(mSnap.x() - attacker.x(), mSnap.y() - attacker.y());
        boolean isCrit = ThreadLocalRandom.current().nextDouble() < attacker.critChance();
        double baseDmg = 18.0 * ((double) attacker.atk() / Math.max(1.0, attacker.atk() + mSnap.def()));
        int damage = Math.max(1, (int) Math.round(baseDmg * (isCrit ? 1.5 : 1.0)));

        target.takeDamage(damage);
        MonsterState.Snapshot after = target.snapshot();

        try {
            String combatJson = PacketCodec.encodeCombatEvent(
                    attacker.id(), after.id(), skillId, damage, isCrit,
                    after.hp(), after.maxHp(), after.x(), after.y());
            broadcastRaw(combatJson);

            if (after.hp() <= 0) {
                String cause = dist > MELEE_RANGE ? "RANGED" : "MELEE";
                String tag = "RANGED".equals(cause) ? "LOGGED_RANGED_KITE_DEATH" : "LOGGED_MELEE_DEATH";
                String drop = "goblin_scout".equals(after.speciesId()) ? "goblin_ear" : "slime_gel";
                attackerSession.state().awardExpAndLoot(35, drop);
                if (playerRepository != null) {
                    playerRepository.save(attackerSession.state().toRecord());
                }
                String deathJson = PacketCodec.encodeEntityDeath(after.id(), attacker.id(), 35, drop, tag);
                broadcastRaw(deathJson);

                if (deathLogger != null) {
                    deathLogger.logDeathAsync(new CombatDeathLogger.CombatDeathRecord(
                            after.id(), after.speciesId(), attacker.id(), cause, dist,
                            after.adaptationLevel(), System.currentTimeMillis()));
                }
            }
        } catch (Exception ignored) {
        }
        return true;
    }

    private MonsterState findAttackTarget(PlayerState.Snapshot attacker, String targetId, double maxRange) {
        if (targetId != null && !targetId.isBlank()) {
            MonsterState explicit = monsters.get(targetId);
            if (explicit != null && explicit.isAlive()) {
                MonsterState.Snapshot snap = explicit.snapshot();
                if (Math.hypot(snap.x() - attacker.x(), snap.y() - attacker.y()) <= maxRange) {
                    return explicit;
                }
            }
            return null;
        }

        MonsterState nearest = null;
        double bestDist = maxRange;
        for (MonsterState m : monsters.values()) {
            if (!m.isAlive()) {
                continue;
            }
            MonsterState.Snapshot snap = m.snapshot();
            double d = Math.hypot(snap.x() - attacker.x(), snap.y() - attacker.y());
            if (d <= bestDist) {
                bestDist = d;
                nearest = m;
            }
        }
        return nearest;
    }

    /**
     * Advances player and monster simulation by dtSeconds.
     */
    public List<PlayerState.Snapshot> tick(double dtSeconds) {
        long nowMs = System.currentTimeMillis();
        List<PlayerState.Snapshot> playerSnapshots = new ArrayList<>(sessions.size());
        for (PlayerSession session : sessions.values()) {
            session.state().step(dtSeconds);
            playerSnapshots.add(session.state().snapshot());
        }
        for (MonsterState monster : monsters.values()) {
            monster.checkRespawn(nowMs);
            monster.stepAi(dtSeconds, playerSnapshots);
        }
        return playerSnapshots;
    }

    /**
     * Advances simulation and broadcasts S2C_WORLD_STATE to every connected player.
     */
    public void tickAndBroadcast(double dtSeconds) {
        if (sessions.isEmpty()) {
            return;
        }
        List<PlayerState.Snapshot> playerSnapshots = tick(dtSeconds);
        processMonsterCounterAttacks(System.currentTimeMillis(), playerSnapshots);
        List<MonsterState.Snapshot> monsterSnapshots = getMonsterSnapshots();
        for (PlayerSession session : sessions.values()) {
            Channel ch = session.channel();
            if (ch != null && ch.isActive()) {
                try {
                    long lastSeq = session.state().snapshot().lastProcessedSeq();
                    String json = PacketCodec.encodeWorldState(lastSeq, playerSnapshots, monsterSnapshots, npcs);
                    ch.writeAndFlush(new TextWebSocketFrame(json));
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void processMonsterCounterAttacks(long nowMs, List<PlayerState.Snapshot> playerSnapshots) {
        for (MonsterState monster : monsters.values()) {
            PlayerState.Snapshot targetSnap = monster.trySelectAttackTarget(nowMs, playerSnapshots);
            if (targetSnap == null) {
                continue;
            }
            PlayerSession targetSession = findSessionByPlayerId(targetSnap.id());
            if (targetSession == null) {
                continue;
            }
            MonsterState.Snapshot mSnap = monster.snapshot();
            double baseDmg = mSnap.atk() * ((double) mSnap.atk() / Math.max(1.0, mSnap.atk() + targetSnap.def()));
            int damage = Math.max(1, (int) Math.round(baseDmg));
            targetSession.state().takeDamage(damage);
            PlayerState.Snapshot after = targetSession.state().snapshot();
            try {
                String combatJson = PacketCodec.encodeCombatEvent(
                        mSnap.id(), after.id(), "monster_bite", damage, false,
                        after.hp(), after.maxHp(), after.x(), after.y());
                broadcastRaw(combatJson);
                if (after.hp() <= 0) {
                    targetSession.state().respawn(SPAWN_X, SPAWN_Y);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private PlayerSession findSessionByPlayerId(String playerId) {
        for (PlayerSession session : sessions.values()) {
            if (playerId.equals(session.state().getId())) {
                return session;
            }
        }
        return null;
    }

    private void broadcastRaw(String json) {
        for (PlayerSession session : sessions.values()) {
            Channel ch = session.channel();
            if (ch != null && ch.isActive()) {
                ch.writeAndFlush(new TextWebSocketFrame(json));
            }
        }
    }

    public record PlayerSession(Channel channel, PlayerState state) {
    }
}
