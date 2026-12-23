package com.javenture.db;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PostgreSQL-backed PlayerRepository with automatic in-memory fallback when DB is offline.
 */
public class PostgresPlayerRepository implements PlayerRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Integer>> INV_TYPE = new TypeReference<>() {};

    private final String jdbcUrl;
    private final String dbUser;
    private final String dbPassword;
    private final Map<String, PlayerRecord> fallbackCache = new ConcurrentHashMap<>();
    private volatile boolean dbAvailable;

    public PostgresPlayerRepository(String jdbcUrl, String dbUser, String dbPassword) {
        this.jdbcUrl = jdbcUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.dbAvailable = initSchema();
    }

    private boolean initSchema() {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
             Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS players (
                        username VARCHAR(64) PRIMARY KEY,
                        class_id VARCHAR(32) NOT NULL,
                        level INT NOT NULL DEFAULT 1,
                        exp INT NOT NULL DEFAULT 0,
                        x DOUBLE PRECISION NOT NULL,
                        y DOUBLE PRECISION NOT NULL,
                        hp INT NOT NULL,
                        inventory_json TEXT NOT NULL DEFAULT '{}'
                    )
                    """);
            return true;
        } catch (Exception e) {
            System.out.println("[PostgresPlayerRepository] PostgreSQL unavailable (" + e.getMessage()
                    + "), using in-memory fallback.");
            return false;
        }
    }

    @Override
    public Optional<PlayerRecord> findByUsername(String username) {
        if (!dbAvailable) {
            return Optional.ofNullable(fallbackCache.get(username));
        }
        String sql = "SELECT username, class_id, level, exp, x, y, hp, inventory_json FROM players WHERE username = ?";
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Map<String, Integer> inv = MAPPER.readValue(rs.getString("inventory_json"), INV_TYPE);
                    return Optional.of(new PlayerRecord(
                            rs.getString("username"),
                            rs.getString("class_id"),
                            rs.getInt("level"),
                            rs.getInt("exp"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getInt("hp"),
                            inv
                    ));
                }
            }
        } catch (Exception e) {
            System.err.println("[PostgresPlayerRepository] findByUsername failed: " + e.getMessage());
        }
        return Optional.ofNullable(fallbackCache.get(username));
    }

    @Override
    public void save(PlayerRecord record) {
        fallbackCache.put(record.username(), record);
        if (!dbAvailable) {
            return;
        }
        String sql = """
                INSERT INTO players (username, class_id, level, exp, x, y, hp, inventory_json)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (username) DO UPDATE SET
                    class_id = EXCLUDED.class_id,
                    level = EXCLUDED.level,
                    exp = EXCLUDED.exp,
                    x = EXCLUDED.x,
                    y = EXCLUDED.y,
                    hp = EXCLUDED.hp,
                    inventory_json = EXCLUDED.inventory_json
                """;
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, record.username());
            ps.setString(2, record.classId());
            ps.setInt(3, record.level());
            ps.setInt(4, record.exp());
            ps.setDouble(5, record.x());
            ps.setDouble(6, record.y());
            ps.setInt(7, record.hp());
            ps.setString(8, MAPPER.writeValueAsString(record.inventory()));
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("[PostgresPlayerRepository] save failed: " + e.getMessage());
        }
    }
}
