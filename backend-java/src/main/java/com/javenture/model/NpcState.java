package com.javenture.model;

/**
 * Represents a non-player character in the world.
 */
public record NpcState(
        String id,
        String name,
        double x,
        double y,
        String facing,
        String mood,
        String activity
) {
}
