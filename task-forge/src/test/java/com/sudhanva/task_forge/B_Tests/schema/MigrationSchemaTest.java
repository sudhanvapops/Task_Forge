package com.sudhanva.task_forge.B_Tests.schema;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Checks the REAL migrations (V1..V3) on a brand new Postgres in Docker.
// Needs Docker running. Nothing here touches your dev database on port 5433.
//
// Testcontainers 2.0.5 (checked with mvn dependency:tree):
// the Postgres container class lives in org.testcontainers.postgresql
// and is NOT generic. Your old disabled tests use the 1.x import.
@SpringBootTest
@Testcontainers
class MigrationSchemaTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer pg = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    // the container is shared by all tests, so clean the rows (children first)
    @BeforeEach
    void cleanTables() {
        jdbc.update("DELETE FROM job_events");
        jdbc.update("DELETE FROM jobs");
    }

    // ==========================================================
    // Helpers
    // ==========================================================

    private UUID insertJob() {
        UUID id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO jobs (id, type, payload) VALUES (?, 'ECHO', ?::jsonb)",
            id, "{\"message\":\"hi\"}");
        return id;
    }

    private void insertEvent(UUID jobId, String from, String to) {
        jdbc.update(
            "INSERT INTO job_events (job_id, from_status, to_status) VALUES (?, ?, ?)",
            jobId, from, to);
    }

    // the write must fail AND the failure must come from the named constraint
    private void assertRejectedBy(String constraintName, Runnable write) {
        DataIntegrityViolationException e =
            assertThrows(DataIntegrityViolationException.class, write::run);
        assertTrue(
            e.getMessage().contains(constraintName),
            "expected " + constraintName + " but got: " + e.getMessage());
    }

    private String plan(Statement st, String sql) throws Exception {
        StringBuilder out = new StringBuilder();
        try (ResultSet rs = st.executeQuery("EXPLAIN " + sql)) {
            while (rs.next()) {
                out.append(rs.getString(1)).append('\n');
            }
        }
        return out.toString();
    }

    // ==========================================================
    // Flyway
    // ==========================================================

    @Test
    void flyway_appliedAtLeastV1toV3_allSuccessful() {
        Integer ok = jdbc.queryForObject(
            "SELECT count(*) FROM flyway_schema_history WHERE success = true",
            Integer.class);
        Integer failed = jdbc.queryForObject(
            "SELECT count(*) FROM flyway_schema_history WHERE success = false",
            Integer.class);

        assertTrue(ok >= 3, "expected V1, V2, V3 applied but found " + ok);
        assertEquals(0, failed);
    }

    // ==========================================================
    // jobs: defaults
    // ==========================================================

    @Test
    void jobs_minimalInsert_defaultsAreFilledIn() {
        UUID id = insertJob();

        Map<String, Object> row =
            jdbc.queryForMap("SELECT * FROM jobs WHERE id = ?", id);

        assertEquals("QUEUED", row.get("status"));
        assertEquals(0, row.get("attempts"));
        assertEquals(1, row.get("max_attempts"));
        assertEquals(0L, row.get("version"));          // bigint -> Long
        assertNotNull(row.get("created_at"));
        assertNotNull(row.get("updated_at"));
        assertNull(row.get("started_at"));
        assertNull(row.get("finished_at"));
        assertNull(row.get("last_error"));
    }

    // ==========================================================
    // jobs: every rule is enforced by its NAMED constraint
    // ==========================================================

    @Test
    void jobs_unknownStatus_rejected() {
        assertRejectedBy("chk_job_status", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, status) VALUES (?, 'ECHO', '{}'::jsonb, 'NOPE')",
            UUID.randomUUID()));
    }

    @Test
    void jobs_lowerCaseStatus_rejected() {
        // values are compared as exact text: 'queued' is not 'QUEUED'
        assertRejectedBy("chk_job_status", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, status) VALUES (?, 'ECHO', '{}'::jsonb, 'queued')",
            UUID.randomUUID()));
    }

    @Test
    void jobs_updateToUnknownStatus_rejected() {
        UUID id = insertJob();

        assertRejectedBy("chk_job_status", () -> jdbc.update(
            "UPDATE jobs SET status = 'LOST' WHERE id = ?", id));
    }

    @Test
    void jobs_everyEnumStatus_accepted() {
        // keep this list equal to your JobStatus enum
        for (String status : List.of("QUEUED", "RUNNING", "SUCCEEDED", "CANCELLED", "RETRY", "DEAD")) {
            UUID id = insertJob();
            assertDoesNotThrow(
                () -> jdbc.update("UPDATE jobs SET status = ? WHERE id = ?", status, id),
                status);
        }
    }

    @Test
    void jobs_unknownType_rejected() {
        assertRejectedBy("chk_job_type", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload) VALUES (?, 'NOPE', '{}'::jsonb)",
            UUID.randomUUID()));
    }

    @Test
    void jobs_negativeAttempts_rejected() {
        assertRejectedBy("chk_attempts", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, attempts) VALUES (?, 'ECHO', '{}'::jsonb, -1)",
            UUID.randomUUID()));
    }

    @Test
    void jobs_zeroMaxAttempts_rejected() {
        assertRejectedBy("chk_max_attempts", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, max_attempts) VALUES (?, 'ECHO', '{}'::jsonb, 0)",
            UUID.randomUUID()));
    }

    @Test
    void jobs_negativeVersion_rejected() {
        assertRejectedBy("chk_version", () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, version) VALUES (?, 'ECHO', '{}'::jsonb, -1)",
            UUID.randomUUID()));
    }

    @Test
    void jobs_nullPayload_rejected() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload) VALUES (?, 'ECHO', NULL)",
            UUID.randomUUID()));
    }

    @Test
    void jobs_lastErrorLongerThan1000_rejected() {
        // the database refuses it, so the APP must shorten messages before saving
        String tooLong = "x".repeat(1001);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
            "INSERT INTO jobs (id, type, payload, last_error) VALUES (?, 'ECHO', '{}'::jsonb, ?)",
            UUID.randomUUID(), tooLong));
    }

    // ==========================================================
    // job_events
    // ==========================================================

    @Test
    void events_firstEventWithNullFromStatus_accepted() {
        UUID id = insertJob();

        assertDoesNotThrow(() -> insertEvent(id, null, "QUEUED"));
    }

    @Test
    void events_unknownJob_rejectedByForeignKey() {
        assertRejectedBy("fk_job_job_events",
            () -> insertEvent(UUID.randomUUID(), "QUEUED", "RUNNING"));
    }

    @Test
    void events_unknownFromStatus_rejected() {
        UUID id = insertJob();

        assertRejectedBy("chk_from_status", () -> insertEvent(id, "NOPE", "RUNNING"));
    }

    @Test
    void events_unknownToStatus_rejected() {
        UUID id = insertJob();

        assertRejectedBy("chk_to_status", () -> insertEvent(id, "QUEUED", "NOPE"));
    }

    @Test
    void events_nullToStatus_rejected() {
        UUID id = insertJob();

        assertThrows(DataIntegrityViolationException.class,
            () -> insertEvent(id, "QUEUED", null));
    }

    @Test
    void events_deleteJobThatHasHistory_rejected() {
        UUID id = insertJob();
        insertEvent(id, null, "QUEUED");

        assertRejectedBy("fk_job_job_events",
            () -> jdbc.update("DELETE FROM jobs WHERE id = ?", id));
    }

    @Test
    void events_ordersById_inInsertionOrder() {
        UUID id = insertJob();
        insertEvent(id, null, "QUEUED");
        insertEvent(id, "QUEUED", "RUNNING");
        insertEvent(id, "RUNNING", "SUCCEEDED");

        List<String> order = jdbc.queryForList(
            "SELECT to_status FROM job_events WHERE job_id = ? ORDER BY id",
            String.class, id);

        assertEquals(List.of("QUEUED", "RUNNING", "SUCCEEDED"), order);
    }

    @Test
    void events_twoEventsInOneTransaction_getDifferentCreatedAt() throws Exception {
        // proves created_at uses clock_timestamp() and NOT now()
        UUID id = insertJob();

        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO job_events (job_id, from_status, to_status) VALUES (?, ?, ?)")) {

                ps.setObject(1, id);
                ps.setNull(2, Types.VARCHAR);
                ps.setString(3, "QUEUED");
                ps.executeUpdate();

                ps.setObject(1, id);
                ps.setString(2, "QUEUED");
                ps.setString(3, "RUNNING");
                ps.executeUpdate();
            }
            c.commit();
        }

        List<OffsetDateTime> times = jdbc.query(
            "SELECT created_at FROM job_events WHERE job_id = ? ORDER BY id",
            (rs, i) -> rs.getObject(1, OffsetDateTime.class),
            id);

        assertEquals(2, times.size());
        assertTrue(times.get(1).isAfter(times.get(0)),
            "same created_at inside one transaction: " + times);
    }

    // ==========================================================
    // Indexes
    // ==========================================================

    @Test
    void indexes_jobEventsHasJobIdThenIdIndex() {
        Integer n = jdbc.queryForObject(
            "SELECT count(*) FROM pg_indexes "
                + "WHERE tablename = 'job_events' AND indexdef LIKE '%(job_id, id)%'",
            Integer.class);

        assertTrue(n >= 1, "no index on job_events (job_id, id)");
    }

    @Test
    void indexes_partialIndexServesQueuedQuery_butNotRunningQuery() throws Exception {
        // On a tiny table Postgres prefers a Seq Scan even when an index exists.
        // SET LOCAL turns Seq Scan off for this one transaction only,
        // so we can see whether the index COULD be used.
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.execute("SET LOCAL enable_seqscan = off");

                String queued = plan(st,
                    "SELECT * FROM jobs WHERE status = 'QUEUED' ORDER BY created_at");
                assertTrue(queued.contains("idx_jobs_status_created_at"), queued);

                // RUNNING is outside the index's WHERE clause: it cannot be used
                String running = plan(st,
                    "SELECT * FROM jobs WHERE status = 'RUNNING' ORDER BY created_at");
                assertFalse(running.contains("idx_jobs_status_created_at"), running);
            } finally {
                c.rollback();   // also drops the SET LOCAL
            }
        }
    }
}