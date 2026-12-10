package sentinelai;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists and queries surveillance incidents in PostgreSQL.
 */
public class IncidentRepository {

    public record IncidentRecord(long id, String eventType, int riskScore, String description, String createdAt) {}

    private final String dbUrl;
    private final String dbUser;
    private final String dbPass;

    public IncidentRepository() {
        this(SentinelConfig.dbUrl(), SentinelConfig.dbUser(), SentinelConfig.dbPass());
    }

    public IncidentRepository(String dbUrl, String dbUser, String dbPass) {
        this.dbUrl = dbUrl;
        this.dbUser = dbUser;
        this.dbPass = dbPass;
    }

    /**
     * Ensures the incidents table exists before writes occur.
     */
    public void ensureSchema() {
        String ddl = """
                CREATE TABLE IF NOT EXISTS incidents (
                    id BIGSERIAL PRIMARY KEY,
                    event_type VARCHAR(100) NOT NULL,
                    risk_score INT NOT NULL,
                    description TEXT NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """;
        try (Connection conn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {
            stmt.execute(ddl);
        } catch (Exception e) {
            System.err.println("Database schema check skipped: " + e.getMessage());
        }
    }

    public void saveAsync(String eventType, int score, String description) {
        Thread writer = new Thread(() -> saveSync(eventType, score, description), "db-incident-writer");
        writer.setDaemon(true);
        writer.start();
    }

    public void saveSync(String eventType, int score, String description) {
        String sql = "INSERT INTO incidents (event_type, risk_score, description) VALUES (?, ?, ?)";
        try (Connection conn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, eventType);
            pstmt.setInt(2, score);
            pstmt.setString(3, description);
            pstmt.executeUpdate();
        } catch (Exception e) {
            System.err.println("Database Error: " + e.getMessage());
        }
    }

    public List<IncidentRecord> fetchRecent(int limit) {
        List<IncidentRecord> results = new ArrayList<>();
        String sql = "SELECT id, event_type, risk_score, description, created_at "
                   + "FROM incidents ORDER BY id DESC LIMIT ?";
        try (Connection conn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, Math.max(1, Math.min(limit, 200)));
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    results.add(new IncidentRecord(
                            rs.getLong("id"),
                            rs.getString("event_type"),
                            rs.getInt("risk_score"),
                            rs.getString("description"),
                            String.valueOf(rs.getTimestamp("created_at"))));
                }
            }
        } catch (Exception e) {
            System.err.println("Database Read Error: " + e.getMessage());
        }
        return results;
    }
}
