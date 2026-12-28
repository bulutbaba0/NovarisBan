package com.novaris.bans;

import java.io.File;
import java.sql.*;
import java.util.*;

public class DatabaseManager {

    private final NovarisBanPlugin plugin;
    private Connection connection;

    public DatabaseManager(NovarisBanPlugin plugin) {
        this.plugin = plugin;
    }

    public void connect() throws SQLException {
        String type = plugin.getConfig().getString("storage.type", "sqlite").toLowerCase(Locale.ROOT);
        if ("mysql".equals(type)) {
            try {
                Class.forName("com.mysql.cj.jdbc.Driver");
            } catch (ClassNotFoundException ignored) {
            }
            String host = plugin.getConfig().getString("storage.mysql.host", "127.0.0.1");
            int port = plugin.getConfig().getInt("storage.mysql.port", 3306);
            String db = plugin.getConfig().getString("storage.mysql.database", "novarisban");
            String user = plugin.getConfig().getString("storage.mysql.username", "root");
            String pass = plugin.getConfig().getString("storage.mysql.password", "");
            String url = "jdbc:mysql://" + host + ":" + port + "/" + db + "?useSSL=false&autoReconnect=true";
            connection = DriverManager.getConnection(url, user, pass);
        } else {
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException ignored) {
            }
            if (!plugin.getDataFolder().exists()) {
                //noinspection ResultOfMethodIgnored
                plugin.getDataFolder().mkdirs();
            }
            File file = new File(plugin.getDataFolder(), "novarisban.db");
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        }
        initTables();
    }

    private void initTables() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS punishments (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    type VARCHAR(16) NOT NULL,
                    target_uuid VARCHAR(36),
                    target_name VARCHAR(32),
                    ip VARCHAR(64),
                    actor VARCHAR(32) NOT NULL,
                    reason VARCHAR(255) NOT NULL,
                    created_at BIGINT NOT NULL,
                    expires_at BIGINT NOT NULL,
                    active INTEGER NOT NULL DEFAULT 1
                )
            """);

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS player_ips (
                    uuid VARCHAR(36) NOT NULL,
                    name VARCHAR(32) NOT NULL,
                    ip VARCHAR(64) NOT NULL,
                    last_seen BIGINT NOT NULL,
                    PRIMARY KEY (uuid, ip)
                )
            """);
        }
    }

    public synchronized void recordIp(String uuid, String name, String ip) {
        if (ip == null || ip.isBlank()) return;
        String sql = """
            INSERT INTO player_ips (uuid, name, ip, last_seen) VALUES (?, ?, ?, ?)
            ON CONFLICT(uuid, ip) DO UPDATE SET name = excluded.name, last_seen = excluded.last_seen
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid);
            ps.setString(2, name);
            ps.setString(3, ip);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("IP kaydi hatasi: " + e.getMessage());
        }
    }

    public synchronized List<String> getAccountsByIp(String ip) {
        List<String> list = new ArrayList<>();
        String sql = "SELECT DISTINCT name FROM player_ips WHERE ip = ? ORDER BY last_seen DESC";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, ip);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("name"));
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("DupeIP hatasi: " + e.getMessage());
        }
        return list;
    }

    public synchronized String getLastIpByName(String name) {
        String sql = "SELECT ip FROM player_ips WHERE LOWER(name) = LOWER(?) ORDER BY last_seen DESC LIMIT 1";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("ip");
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("IP sorgu hatasi: " + e.getMessage());
        }
        return null;
    }

    public synchronized void insertPunishment(Punishment p) {
        String sql = """
            INSERT INTO punishments (type, target_uuid, target_name, ip, actor, reason, created_at, expires_at, active)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, p.type());
            ps.setString(2, p.targetUuid());
            ps.setString(3, p.targetName());
            ps.setString(4, p.ip());
            ps.setString(5, p.actor());
            ps.setString(6, p.reason());
            ps.setLong(7, p.createdAt());
            ps.setLong(8, p.expiresAt());
            ps.setInt(9, p.active() ? 1 : 0);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Ceza kayit hatasi: " + e.getMessage());
        }
    }

    public synchronized int deactivate(String type, String targetNameOrIp, boolean byIp) {
        String sql = byIp
                ? "UPDATE punishments SET active = 0 WHERE type = ? AND ip = ? AND active = 1"
                : "UPDATE punishments SET active = 0 WHERE type = ? AND LOWER(target_name) = LOWER(?) AND active = 1";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, type);
            ps.setString(2, targetNameOrIp);
            return ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Ceza kaldirma hatasi: " + e.getMessage());
            return 0;
        }
    }

    public synchronized Punishment getActivePunishment(String type, String uuid, String name, String ip) {
        String sql = """
            SELECT * FROM punishments
            WHERE type = ? AND active = 1 AND (
                (? IS NOT NULL AND target_uuid = ?) OR
                (? IS NOT NULL AND LOWER(target_name) = LOWER(?)) OR
                (? IS NOT NULL AND ip = ?)
            )
            ORDER BY id DESC LIMIT 1
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, type);
            ps.setString(2, uuid); ps.setString(3, uuid);
            ps.setString(4, name); ps.setString(5, name);
            ps.setString(6, ip);   ps.setString(7, ip);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Punishment p = map(rs);
                    if (p.isExpired()) {
                        expireById(p.id());
                        return null;
                    }
                    return p;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Ceza okuma hatasi: " + e.getMessage());
        }
        return null;
    }

    private void expireById(long id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("UPDATE punishments SET active = 0 WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    private Punishment map(ResultSet rs) throws SQLException {
        return new Punishment(
                rs.getLong("id"),
                rs.getString("type"),
                rs.getString("target_uuid"),
                rs.getString("target_name"),
                rs.getString("ip"),
                rs.getString("actor"),
                rs.getString("reason"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                rs.getInt("active") == 1
        );
    }

    public void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            } finally {
                connection = null;
            }
        }
    }
}
