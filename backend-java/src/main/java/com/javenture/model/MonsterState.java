package com.javenture.model;

import com.javenture.world.WorldMap;

import java.util.Collection;

/**
 * Server-authoritative monster entity driven by Utility AI weights.
 * Weights can be updated offline by ai-pipeline/scripts/train_monster_ai.py.
 */
public class MonsterState {

    private final String id;
    private final String speciesId;
    private final double spawnX;
    private final double spawnY;

    private double x;
    private double y;
    private String facing = "down";
    private int hp;
    private final int maxHp;
    private final int atk;
    private final int def;
    private final double spd;

    private String aiState = "IDLE";
    private int adaptationLevel;
    private UtilityWeights weights;
    private long respawnAtMs = 0L;
    private long lastAttackAtMs = 0L;
    private static final long ATTACK_COOLDOWN_MS = 1500L;

    public MonsterState(
            String id,
            String speciesId,
            double x,
            double y,
            int maxHp,
            int atk,
            int def,
            double spd,
            int adaptationLevel,
            UtilityWeights weights
    ) {
        this.id = id;
        this.speciesId = speciesId;
        this.spawnX = x;
        this.spawnY = y;
        this.x = x;
        this.y = y;
        this.maxHp = maxHp;
        this.hp = maxHp;
        this.atk = atk;
        this.def = def;
        this.spd = spd;
        this.adaptationLevel = adaptationLevel;
        this.weights = weights;
    }

    public synchronized boolean isAlive() {
        return hp > 0;
    }

    public synchronized int takeDamage(int amount) {
        if (hp <= 0) {
            return 0;
        }
        int actual = Math.min(hp, Math.max(1, amount));
        hp -= actual;
        if (hp == 0) {
            aiState = "DEAD";
            respawnAtMs = System.currentTimeMillis() + 5000L;
        }
        return actual;
    }

    public synchronized void checkRespawn(long nowMs) {
        if (hp <= 0 && respawnAtMs > 0 && nowMs >= respawnAtMs) {
            this.hp = this.maxHp;
            this.x = this.spawnX;
            this.y = this.spawnY;
            this.aiState = "IDLE";
            this.respawnAtMs = 0L;
        }
    }

    public synchronized void updateWeights(UtilityWeights newWeights, int newAdaptationLevel) {
        this.weights = newWeights;
        this.adaptationLevel = newAdaptationLevel;
    }

    /**
     * Evaluates Utility AI scores and moves the monster toward/around the chosen player target.
     */
    public synchronized void stepAi(double dtSeconds, Collection<PlayerState.Snapshot> players) {
        if (hp <= 0 || players.isEmpty()) {
            if (hp > 0) {
                aiState = "IDLE";
            }
            return;
        }

        PlayerState.Snapshot target = pickTarget(players);
        if (target == null) {
            aiState = "IDLE";
            return;
        }

        double dx = target.x() - x;
        double dy = target.y() - y;
        double dist = Math.hypot(dx, dy);
        if (dist > 260.0) {
            aiState = "IDLE";
            return;
        }

        double hpRatio = (double) hp / maxHp;
        double chaseScore = weights.wChase() * (dist > 22.0 ? 1.0 : 0.2);
        double flankScore = weights.wFlank() * (dist > 24.0 && dist < 140.0 ? 1.1 : 0.3);
        double callAllyScore = weights.wCallAlly() * (hpRatio < 0.4 ? 1.5 : 0.1);
        double retreatScore = weights.wRetreat() * (hpRatio < 0.25 ? 1.4 : 0.1);

        double moveX = 0.0;
        double moveY = 0.0;

        if (retreatScore >= chaseScore && retreatScore >= flankScore && retreatScore >= callAllyScore) {
            aiState = "RETREATING";
            if (dist > 1e-3) {
                moveX = -dx / dist;
                moveY = -dy / dist;
            }
        } else if (callAllyScore > chaseScore && callAllyScore >= flankScore) {
            aiState = "CALLING_ALLY";
        } else if (flankScore > chaseScore) {
            aiState = "FLANKING";
            if (dist > 1e-3) {
                // Blend forward approach with perpendicular strafe
                double nx = dx / dist;
                double ny = dy / dist;
                moveX = (nx * 0.6) - (ny * 0.8);
                moveY = (ny * 0.6) + (nx * 0.8);
                double m = Math.hypot(moveX, moveY);
                moveX /= m;
                moveY /= m;
            }
        } else {
            aiState = "CHASING";
            if (dist > 18.0) {
                moveX = dx / dist;
                moveY = dy / dist;
            }
        }

        double nextX = WorldMap.clampX(x + moveX * spd * dtSeconds);
        double nextY = WorldMap.clampY(y + moveY * spd * dtSeconds);
        if (!WorldMap.collidesWithObstacle(nextX, y)) {
            x = nextX;
        }
        if (!WorldMap.collidesWithObstacle(x, nextY)) {
            y = nextY;
        }

        if (Math.abs(moveX) > 0.05 || Math.abs(moveY) > 0.05) {
            if (Math.abs(moveX) >= Math.abs(moveY)) {
                facing = moveX >= 0 ? "right" : "left";
            } else {
                facing = moveY >= 0 ? "down" : "up";
            }
        }
    }

    private PlayerState.Snapshot pickTarget(Collection<PlayerState.Snapshot> players) {
        PlayerState.Snapshot best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (PlayerState.Snapshot p : players) {
            double dist = Math.hypot(p.x() - x, p.y() - y);
            double proximityScore = 1.0 / (1.0 + dist * 0.02);
            double lowHpBonus = weights.wFocusLowHp() * (1.0 - ((double) p.hp() / Math.max(1, p.maxHp())));
            double total = proximityScore + lowHpBonus;
            if (total > bestScore) {
                bestScore = total;
                best = p;
            }
        }
        return best;
    }

    public synchronized PlayerState.Snapshot trySelectAttackTarget(long nowMs, Collection<PlayerState.Snapshot> players) {
        if (hp <= 0 || nowMs - lastAttackAtMs < ATTACK_COOLDOWN_MS) {
            return null;
        }
        PlayerState.Snapshot target = pickTarget(players);
        if (target == null) {
            return null;
        }
        double dist = Math.hypot(target.x() - x, target.y() - y);
        if (dist <= 28.0) {
            lastAttackAtMs = nowMs;
            return target;
        }
        return null;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(id, speciesId, x, y, facing, hp, maxHp, atk, def, aiState, adaptationLevel);
    }

    public record UtilityWeights(
            double wChase,
            double wFlank,
            double wDodgeProjectile,
            double wCallAlly,
            double wFocusLowHp,
            double wRetreat
    ) {
        public static UtilityWeights defaultFor(String speciesId) {
            return switch (speciesId) {
                case "goblin_scout" -> new UtilityWeights(0.8, 0.9, 0.6, 0.5, 0.7, 0.3);
                default -> new UtilityWeights(1.0, 0.2, 0.1, 0.6, 0.2, 0.1);
            };
        }
    }

    public record Snapshot(
            String id,
            String speciesId,
            double x,
            double y,
            String facing,
            int hp,
            int maxHp,
            int atk,
            int def,
            String aiState,
            int adaptationLevel
    ) {
    }
}
