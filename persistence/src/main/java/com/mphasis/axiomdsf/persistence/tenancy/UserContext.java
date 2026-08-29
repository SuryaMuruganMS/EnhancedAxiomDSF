package com.mphasis.axiomdsf.persistence.tenancy;

/**
 * Holds the operator whose data the current request is touching.
 *
 * <p>Every request carries an {@code X-Axiom-User} header; a filter puts the
 * value here for the life of the request and clears it afterwards. The routing
 * DataSource reads it to pick that operator's SQLite file, and FileStorageService
 * reads it to pick their workspace directory — so two operators on the same
 * server never see each other's workspaces, requirements, or agent artifacts.
 *
 * <p>ThreadLocal is the right tool here because the whole request/agent path is
 * synchronous per thread. Background agent threads inherit the value explicitly
 * via {@link #runAs} rather than by accident.
 */
public final class UserContext {

    /** Used when no operator has been identified (CLI runs, health checks). */
    public static final String DEFAULT_USER = "default";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private UserContext() {}

    public static void set(String user) {
        CURRENT.set(normalize(user));
    }

    public static String get() {
        String u = CURRENT.get();
        return u == null ? DEFAULT_USER : u;
    }

    public static void clear() {
        CURRENT.remove();
    }

    /**
     * Run work as a specific operator, restoring the previous value afterwards.
     * Background agent threads must use this — they do not inherit the ThreadLocal
     * from the request thread that spawned them.
     */
    public static <T> T runAs(String user, java.util.function.Supplier<T> work) {
        String previous = CURRENT.get();
        try {
            set(user);
            return work.get();
        } finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }

    public static void runAs(String user, Runnable work) {
        runAs(user, () -> { work.run(); return null; });
    }

    /**
     * Reduce a display name to something safe for a filename and a datasource key.
     * Anything outside [a-z0-9_-] is dropped, so a name can never escape the
     * data directory via path traversal.
     */
    public static String normalize(String raw) {
        if (raw == null) return DEFAULT_USER;
        String s = raw.trim().toLowerCase()
                .replaceAll("[^a-z0-9_-]", "-")
                .replaceAll("-{2,}", "-")
                .replaceAll("^-|-$", "");
        if (s.isEmpty()) return DEFAULT_USER;
        return s.length() > 48 ? s.substring(0, 48) : s;
    }
}
