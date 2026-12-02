package io.github.mkhalifa.miracast;

/** Auto-off timing: how long the receiver may sit idle before it switches itself off. */
final class IdlePolicy {
    static final long LISTEN_MS = 15 * 60_000L;
    static final long RETRY_MS = 2 * 60_000L;

    private IdlePolicy() {
    }

    /** Delay before auto-off, or 0 for no timer (receiver off or a session is live). */
    static long delayMs(boolean enabled, boolean sessionActive, boolean afterSession) {
        if (!enabled || sessionActive) return 0;
        return afterSession ? RETRY_MS : LISTEN_MS;
    }
}
