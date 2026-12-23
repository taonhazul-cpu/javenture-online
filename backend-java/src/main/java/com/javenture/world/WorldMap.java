package com.javenture.world;

import java.util.List;

/**
 * Defines 16-bit map boundaries (40x30 tiles of 16x16 px = 640x480)
 * and solid obstacles shared with client-app/scripts/GridMap16Bit.gd.
 */
public final class WorldMap {

    public static final double TILE_SIZE = 16.0;
    public static final double MAP_WIDTH = 40 * TILE_SIZE;  // 640
    public static final double MAP_HEIGHT = 30 * TILE_SIZE; // 480
    private static final double ENTITY_HALF = 6.0;

    private static final List<Rect> OBSTACLES = List.of(
            new Rect(5 * TILE_SIZE, 3 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE),   // Village house/rock NW
            new Rect(14 * TILE_SIZE, 3 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE),  // Village house NE
            new Rect(16 * TILE_SIZE, 12 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE), // Forest boulder
            new Rect(24 * TILE_SIZE, 8 * TILE_SIZE, 2 * TILE_SIZE, 3 * TILE_SIZE)   // Ancient pillar
    );

    private WorldMap() {
    }

    public static double clampX(double x) {
        return Math.max(ENTITY_HALF, Math.min(MAP_WIDTH - ENTITY_HALF, x));
    }

    public static double clampY(double y) {
        return Math.max(ENTITY_HALF, Math.min(MAP_HEIGHT - ENTITY_HALF, y));
    }

    public static boolean collidesWithObstacle(double x, double y) {
        for (Rect r : OBSTACLES) {
            if (x + ENTITY_HALF > r.x() && x - ENTITY_HALF < r.x() + r.w()
                    && y + ENTITY_HALF > r.y() && y - ENTITY_HALF < r.y() + r.h()) {
                return true;
            }
        }
        return false;
    }

    public record Rect(double x, double y, double w, double h) {
    }
}
