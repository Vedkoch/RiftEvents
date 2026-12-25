package dev.riftevents.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

/**
 * JDBC storage for SQLite and MySQL. Plain portable SQL (update-then-insert instead of dialect upserts).
 * All methods are synchronized and blocking; callers run them off the main thread.
 */
public final class SqlStorage implements AutoCloseable {
    private final String url;
    private final String user;
    private final String pass;
    private final String driver;
    private Connection conn;

    private SqlStorage(String url, String user, String pass, String driver) {
        this.url = url;
        this.user = user;
        this.pass = pass;
        this.driver = driver;
    }

    public static SqlStorage sqlite(File file) {
        return new SqlStorage("jdbc:sqlite:" + file.getAbsolutePath(), null, null, "org.sqlite.JDBC");
    }

    public static SqlStorage mysql(String host, int port, String database, String user, String pass, boolean ssl) {
        String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useSSL=" + ssl + "&allowPublicKeyRetrieval=true&characterEncoding=utf8&autoReconnect=true";
        return new SqlStorage(url, user, pass, "com.mysql.cj.jdbc.Driver");
    }

    public synchronized void init() throws SQLException {
        try {
            Class.forName(driver);
        } catch (ClassNotFoundException e) {
            throw new SQLException("JDBC driver not found: " + driver, e);
        }
        Connection c = connection();
        try (Statement st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS rift_players (uuid VARCHAR(36) PRIMARY KEY, name VARCHAR(32), "
                    + "entered BIGINT, completed BIGINT, failed BIGINT, kills BIGINT, bosses BIGINT, objectives BIGINT, "
                    + "rewards BIGINT, play_seconds BIGINT)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS rift_type_completions (uuid VARCHAR(36), type_id VARCHAR(64), "
                    + "completions BIGINT, PRIMARY KEY (uuid, type_id))");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS rift_collectibles (uuid VARCHAR(36), collectible_id VARCHAR(64), "
                    + "amount BIGINT, PRIMARY KEY (uuid, collectible_id))");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS rift_claims (rift_id VARCHAR(16), uuid VARCHAR(36), kind VARCHAR(32), "
                    + "PRIMARY KEY (rift_id, uuid, kind))");
        }
    }

    private Connection connection() throws SQLException {
        if (conn == null || conn.isClosed()) {
            conn = user == null ? DriverManager.getConnection(url) : DriverManager.getConnection(url, user, pass);
        }
        return conn;
    }

    /** Returns stored stats, or fresh empty stats when the player is unknown. */
    public synchronized PlayerStats load(UUID id, String name) throws SQLException {
        Connection c = connection();
        PlayerStats s = new PlayerStats(id, name);
        try (PreparedStatement ps = c.prepareStatement("SELECT entered, completed, failed, kills, bosses, objectives, rewards, play_seconds FROM rift_players WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    s.entered = rs.getLong(1);
                    s.completed = rs.getLong(2);
                    s.failed = rs.getLong(3);
                    s.kills = rs.getLong(4);
                    s.bosses = rs.getLong(5);
                    s.objectives = rs.getLong(6);
                    s.rewards = rs.getLong(7);
                    s.playSeconds = rs.getLong(8);
                }
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT type_id, completions FROM rift_type_completions WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) s.completions.put(rs.getString(1), rs.getInt(2));
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT collectible_id, amount FROM rift_collectibles WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) s.collectibles.put(rs.getString(1), rs.getInt(2));
            }
        }
        return s;
    }

    public synchronized void save(PlayerStats s) throws SQLException {
        Connection c = connection();
        boolean auto = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            String id = s.uuid.toString();
            int updated;
            try (PreparedStatement ps = c.prepareStatement("UPDATE rift_players SET name=?, entered=?, completed=?, failed=?, kills=?, bosses=?, objectives=?, rewards=?, play_seconds=? WHERE uuid=?")) {
                ps.setString(1, s.name);
                ps.setLong(2, s.entered);
                ps.setLong(3, s.completed);
                ps.setLong(4, s.failed);
                ps.setLong(5, s.kills);
                ps.setLong(6, s.bosses);
                ps.setLong(7, s.objectives);
                ps.setLong(8, s.rewards);
                ps.setLong(9, s.playSeconds);
                ps.setString(10, id);
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO rift_players (uuid, name, entered, completed, failed, kills, bosses, objectives, rewards, play_seconds) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, id);
                    ps.setString(2, s.name);
                    ps.setLong(3, s.entered);
                    ps.setLong(4, s.completed);
                    ps.setLong(5, s.failed);
                    ps.setLong(6, s.kills);
                    ps.setLong(7, s.bosses);
                    ps.setLong(8, s.objectives);
                    ps.setLong(9, s.rewards);
                    ps.setLong(10, s.playSeconds);
                    ps.executeUpdate();
                }
            }
            replaceMap(c, "rift_type_completions", "type_id", "completions", id, s.completions);
            replaceMap(c, "rift_collectibles", "collectible_id", "amount", id, s.collectibles);
            c.commit();
        } catch (SQLException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(auto);
        }
    }

    private void replaceMap(Connection c, String table, String keyCol, String valCol, String uuid,
                            Map<String, Integer> values) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM " + table + " WHERE uuid = ?")) {
            ps.setString(1, uuid);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO " + table + " (uuid, " + keyCol + ", " + valCol + ") VALUES (?,?,?)")) {
            for (Map.Entry<String, Integer> e : values.entrySet()) {
                ps.setString(1, uuid);
                ps.setString(2, e.getKey());
                ps.setInt(3, e.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public synchronized boolean hasClaim(String riftId, UUID player, String kind) throws SQLException {
        try (PreparedStatement ps = connection().prepareStatement("SELECT 1 FROM rift_claims WHERE rift_id=? AND uuid=? AND kind=?")) {
            ps.setString(1, riftId);
            ps.setString(2, player.toString());
            ps.setString(3, kind);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Records a claim. Returns false if it already existed (duplicate). */
    public synchronized boolean recordClaim(String riftId, UUID player, String kind) throws SQLException {
        if (hasClaim(riftId, player, kind)) return false;
        try (PreparedStatement ps = connection().prepareStatement("INSERT INTO rift_claims (rift_id, uuid, kind) VALUES (?,?,?)")) {
            ps.setString(1, riftId);
            ps.setString(2, player.toString());
            ps.setString(3, kind);
            ps.executeUpdate();
            return true;
        }
    }

    @Override
    public synchronized void close() {
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException ignored) {
                // closing on shutdown
            }
            conn = null;
        }
    }
}
