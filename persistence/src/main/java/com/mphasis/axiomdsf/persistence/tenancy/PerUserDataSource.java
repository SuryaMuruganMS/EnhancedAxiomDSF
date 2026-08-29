package com.mphasis.axiomdsf.persistence.tenancy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Routes every connection to the SQLite file belonging to the current operator.
 *
 * <p>Each operator gets {@code data/users/<user>/axiomdsf.db}. Files are created
 * and schema-initialised the first time that operator is seen, so signing in
 * with a new name is all it takes to get a clean, isolated database.
 *
 * <p>SQLite tolerates exactly one writer, and the agent pipeline writes from a
 * background thread while the UI polls — so each pool is capped at a single
 * connection, matching the single-datasource behaviour the app already relied on.
 */
public class PerUserDataSource extends AbstractRoutingDataSource {

    private static final Logger logger = LoggerFactory.getLogger(PerUserDataSource.class);

    private final Map<Object, Object> pools = new ConcurrentHashMap<>();
    private final String schemaSql;

    public PerUserDataSource(String schemaSql) {
        this.schemaSql = schemaSql;
        // A default target is required before afterPropertiesSet(); the real
        // lookup happens per-request in determineTargetDataSource().
        DataSource fallback = poolFor(UserContext.DEFAULT_USER);
        pools.put(UserContext.DEFAULT_USER, fallback);
        setTargetDataSources(pools);
        setDefaultTargetDataSource(fallback);
        afterPropertiesSet();
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return UserContext.get();
    }

    /**
     * Create the pool on first sight of an operator rather than failing the
     * lookup — a new name should just work.
     */
    @Override
    protected DataSource determineTargetDataSource() {
        String user = UserContext.get();
        pools.computeIfAbsent(user, k -> {
            DataSource ds = poolFor(user);
            // Re-publish so AbstractRoutingDataSource's resolved map sees it.
            setTargetDataSources(pools);
            afterPropertiesSet();
            return ds;
        });
        return (DataSource) pools.get(user);
    }

    private DataSource poolFor(String user) {
        Path dir = Paths.get("data", "users", user).toAbsolutePath();
        try {
            Files.createDirectories(dir);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot create data directory for operator " + user, e);
        }
        Path db = dir.resolve("axiomdsf.db");

        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:sqlite:" + db.toString().replace('\\', '/') + "?journal_mode=WAL");
        cfg.setDriverClassName("org.sqlite.JDBC");
        cfg.setMaximumPoolSize(1);          // SQLite: one writer
        cfg.setPoolName("axiom-" + user);
        HikariDataSource ds = new HikariDataSource(cfg);

        initSchema(ds, user);
        logger.info("Operator '{}' bound to {}", user, db);
        return ds;
    }

    /** Apply schema.sql to a freshly created operator database. */
    private void initSchema(DataSource ds, String user) {
        if (schemaSql == null || schemaSql.isBlank()) return;
        try (var conn = ds.getConnection(); var st = conn.createStatement()) {
            for (String stmt : schemaSql.split(";")) {
                String s = stmt.trim();
                if (s.isEmpty() || s.startsWith("--")) continue;
                st.execute(s);
            }
        } catch (Exception e) {
            logger.warn("Schema init failed for operator {}: {}", user, e.getMessage());
        }
    }
}
