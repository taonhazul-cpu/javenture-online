package com.javenture.model;

import com.javenture.db.PlayerRepository;
import com.javenture.world.WorldMap;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Server-authoritative state for a connected player.
 * Coordinates (x, y), collision, leveling, and derived stats align with docs/GAME_DESIGN.md.
 */
public class PlayerState {

    private static final double SPRINT_MULTIPLIER = 1.35;
    private static final double EPSILON = 1e-6;

    private final String id;
    private final String name;
    private final String classId;

    private double x;
    private double y;
    private String facing = "down";
    private String state = "IDLE";

    private double inputDx;
    private double inputDy;
    private boolean sprint;
    private long lastProcessedSeq;

    private int level = 1;
    private int exp = 0;
    private int hp;
    private int maxHp;
    private int mp;
    private int maxMp;
    private int atk;
    private int def;
    private double spd;
    private double critChance;
    private final Map<String, Integer> inventory = new HashMap<>();

    public PlayerState(String id, String name, String classId, double spawnX, double spawnY) {
        this.id = id;
        this.name = name;
        this.classId = (classId == null || classId.isBlank()) ? "Bladeborn" : classId;
        this.x = spawnX;
        this.y = spawnY;
        initStatsForClass(this.classId);
    }

    public synchronized void restoreFromRecord(PlayerRepository.PlayerRecord record) {
        this.level = Math.max(1, record.level());
        this.exp = Math.max(0, record.exp());
        initStatsForClass(this.classId);
        this.x = WorldMap.clampX(record.x());
        this.y = WorldMap.clampY(record.y());
        if (WorldMap.collidesWithObstacle(this.x, this.y)) {
            this.x = 160.0;
            this.y = 128.0;
        }
        this.hp = Math.max(1, Math.min(this.maxHp, record.hp()));
        if (record.inventory() != null) {
            this.inventory.clear();
            this.inventory.putAll(record.inventory());
        }
    }

    private void initStatsForClass(String cls) {
        int vit;
        int intel;
        int agi;
        int str;
        switch (cls) {
            case "Arcanist" -> {
                str = 2;
                agi = 4;
                intel = 10;
                vit = 4;
            }
            case "Shadowstep" -> {
                str = 6;
                agi = 10;
                intel = 3;
                vit = 4;
            }
            default -> { // Bladeborn
                str = 8;
                agi = 5;
                intel = 2;
                vit = 8;
            }
        }
        this.maxHp = 50 + (vit * 12) + (level * 10);
        this.hp = this.maxHp;
        this.maxMp = 30 + (intel * 10) + (level * 5);
        this.mp = this.maxMp;
        this.atk = (int) Math.round(5 + (str * 2.2) + 8 + (level - 1) * 2);
        this.def = (int) Math.round(2 + (vit * 1.1));
        this.spd = 80.0 + (agi * 1.5);
        this.critChance = Math.min(0.50, 0.05 + agi * 0.004);
    }

    public synchronized void applyMoveInput(double dx, double dy, String facing, boolean sprint, long seq) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            dx = 0.0;
            dy = 0.0;
        }
        double mag = Math.hypot(dx, dy);
        if (mag > 1.0) {
            dx /= mag;
            dy /= mag;
        } else if (mag < EPSILON) {
            dx = 0.0;
            dy = 0.0;
        }

        this.inputDx = dx;
        this.inputDy = dy;
        this.sprint = sprint;
        if (facing != null && !facing.isBlank()) {
            this.facing = facing;
        }
        if (seq > this.lastProcessedSeq) {
            this.lastProcessedSeq = seq;
        }
        this.state = (mag >= EPSILON) ? "MOVING" : "IDLE";
    }

    /**
     * Advances player position by dtSeconds with map boundary and obstacle collision.
     */
    public synchronized void step(double dtSeconds) {
        if (Math.hypot(inputDx, inputDy) < EPSILON) {
            this.state = "IDLE";
            return;
        }
        double effectiveSpd = sprint ? spd * SPRINT_MULTIPLIER : spd;
        double nextX = WorldMap.clampX(this.x + inputDx * effectiveSpd * dtSeconds);
        double nextY = WorldMap.clampY(this.y + inputDy * effectiveSpd * dtSeconds);

        if (!WorldMap.collidesWithObstacle(nextX, this.y)) {
            this.x = nextX;
        }
        if (!WorldMap.collidesWithObstacle(this.x, nextY)) {
            this.y = nextY;
        }
        this.state = "MOVING";
    }

    public synchronized int takeDamage(int rawDamage) {
        int actual = Math.min(hp, Math.max(1, rawDamage));
        hp -= actual;
        return actual;
    }

    public synchronized void respawn(double spawnX, double spawnY) {
        this.x = spawnX;
        this.y = spawnY;
        this.hp = this.maxHp;
        this.mp = this.maxMp;
        this.state = "IDLE";
    }

    public synchronized boolean awardExpAndLoot(int expGained, String itemId) {
        this.exp += Math.max(0, expGained);
        if (itemId != null && !itemId.isBlank()) {
            this.inventory.merge(itemId, 1, Integer::sum);
        }
        boolean leveledUp = false;
        while (this.exp >= this.level * 100) {
            this.exp -= this.level * 100;
            this.level += 1;
            initStatsForClass(this.classId);
            leveledUp = true;
        }
        return leveledUp;
    }

    public synchronized PlayerRepository.PlayerRecord toRecord() {
        return new PlayerRepository.PlayerRecord(
                name, classId, level, exp, x, y, hp, Map.copyOf(inventory));
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(
                id, name, classId, level, exp, x, y, facing,
                hp, maxHp, mp, maxMp, atk, def, spd, critChance, state, lastProcessedSeq,
                Collections.unmodifiableMap(new HashMap<>(inventory)));
    }

    public String getId() {
        return id;
    }

    public record Snapshot(
            String id,
            String name,
            String classId,
            int level,
            int exp,
            double x,
            double y,
            String facing,
            int hp,
            int maxHp,
            int mp,
            int maxMp,
            int atk,
            int def,
            double spd,
            double critChance,
            String state,
            long lastProcessedSeq,
            Map<String, Integer> inventory
    ) {
    }
}
