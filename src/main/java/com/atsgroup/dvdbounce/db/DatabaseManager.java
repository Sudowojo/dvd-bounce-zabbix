package com.atsgroup.dvdbounce.db;

import com.atsgroup.dvdbounce.Main;
import com.atsgroup.dvdbounce.sim.SimState;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.Instant;

/**
 * Manages MariaDB persistence for the simulation.
 * Tables:
 *   dvdb_state        — single-row key/value counters
 *   dvdb_corner_hits  — audit log of every corner hit (timestamp)
 */
public class DatabaseManager {

    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);

    private HikariDataSource ds;
    private boolean available = false;

    public void init() {
        String url  = Main.strConfig("db.url",      "DVDB_DB_URL",      null);
        String user = Main.strConfig("db.user",     "DVDB_DB_USER",     "dvdbounce");
        String pass = Main.strConfig("db.password", "DVDB_DB_PASSWORD", "dvdbounce");

        if (url == null || url.isBlank()) {
            log.warn("No DB URL configured (db.url / DVDB_DB_URL). Running in memory-only mode.");
            return;
        }

        try {
            HikariConfig cfg = new HikariConfig();
            cfg.setJdbcUrl(url);
            cfg.setUsername(user);
            cfg.setPassword(pass);
            cfg.setMaximumPoolSize(5);
            cfg.setConnectionTimeout(5000);
            cfg.setInitializationFailTimeout(10000);
            cfg.setPoolName("dvdb-pool");

            ds = new HikariDataSource(cfg);
            createSchema();
            available = true;
            log.info("Database connected: {}", url);
        } catch (Exception e) {
            log.error("DB init failed — running in memory-only mode. Cause: {}", e.getMessage());
            available = false;
        }
    }

    private void createSchema() throws SQLException {
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS dvdb_state (
                    key_name    VARCHAR(64) PRIMARY KEY,
                    value_long  BIGINT NOT NULL DEFAULT 0
                ) ENGINE=InnoDB
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS dvdb_corner_hits (
                    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
                    hit_time   TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                ) ENGINE=InnoDB
                """);
        }
    }

    public SimState loadState() {
        if (!available) return SimState.zero();
        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement(
                "SELECT key_name, value_long FROM dvdb_state WHERE key_name IN (?,?,?,?,?,?)")) {
            ps.setString(1, "totalBounces");
            ps.setString(2, "cornerHits");
            ps.setString(3, "hitsTop");
            ps.setString(4, "hitsBottom");
            ps.setString(5, "hitsLeft");
            ps.setString(6, "hitsRight");
            ResultSet rs = ps.executeQuery();
            long tb=0, ch=0, ht=0, hb=0, hl=0, hr=0;
            while (rs.next()) {
                switch (rs.getString("key_name")) {
                    case "totalBounces" -> tb = rs.getLong("value_long");
                    case "cornerHits"   -> ch = rs.getLong("value_long");
                    case "hitsTop"      -> ht = rs.getLong("value_long");
                    case "hitsBottom"   -> hb = rs.getLong("value_long");
                    case "hitsLeft"     -> hl = rs.getLong("value_long");
                    case "hitsRight"    -> hr = rs.getLong("value_long");
                }
            }
            log.info("Loaded state from DB: totalBounces={}", tb);
            return new SimState(tb, ch, ht, hb, hl, hr);
        } catch (Exception e) {
            log.error("Failed to load state from DB", e);
            return SimState.zero();
        }
    }

    public void saveState(SimState s) {
        if (!available) return;
        try (Connection c = ds.getConnection()) {
            upsert(c, "totalBounces", s.totalBounces);
            upsert(c, "cornerHits",   s.cornerHits);
            upsert(c, "hitsTop",      s.hitsTop);
            upsert(c, "hitsBottom",   s.hitsBottom);
            upsert(c, "hitsLeft",     s.hitsLeft);
            upsert(c, "hitsRight",    s.hitsRight);
        } catch (Exception e) {
            log.error("Failed to save state to DB", e);
        }
    }

    private void upsert(Connection c, String key, long value) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO dvdb_state (key_name, value_long) VALUES (?,?) " +
                "ON DUPLICATE KEY UPDATE value_long=?")) {
            ps.setString(1, key);
            ps.setLong(2, value);
            ps.setLong(3, value);
            ps.executeUpdate();
        }
    }

    public void recordCornerHit(Instant when) {
        if (!available) return;
        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement(
                "INSERT INTO dvdb_corner_hits (hit_time) VALUES (?)")) {
            ps.setTimestamp(1, Timestamp.from(when));
            ps.executeUpdate();
        } catch (Exception e) {
            log.warn("Failed to record corner hit", e);
        }
    }

    public void close() {
        if (ds != null) ds.close();
    }
}
