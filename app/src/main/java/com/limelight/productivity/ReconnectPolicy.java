package com.limelight.productivity;

public final class ReconnectPolicy {
    public static final long MAX_RECONNECT_MS = 120_000;
    private static final long[] DELAYS_MS = { 0, 1_000, 2_000, 4_000, 8_000 };
    private long windowStartedMs;
    private int nextAttempt = 1;

    public void begin(long nowMs) {
        windowStartedMs = nowMs;
        nextAttempt = 1;
    }

    public boolean canAttempt(long nowMs) {
        return canAttempt(windowStartedMs, nowMs);
    }

    public long nextDelay(long nowMs) {
        return canAttempt(nowMs) ? delayBeforeAttempt(nextAttempt++) : -1;
    }

    public boolean shouldRetry(int terminationError, boolean userDisconnected, boolean pairingLost) {
        // A graceful termination means the host or user ended the work session.
        return !userDisconnected && !pairingLost && terminationError != 0 &&
                terminationError != 401 && terminationError != 403;
    }

    public long delayBeforeAttempt(int attempt) {
        if (attempt < 0) {
            throw new IllegalArgumentException("Negative attempt");
        }
        return attempt < DELAYS_MS.length ? DELAYS_MS[attempt] : 10_000;
    }

    public boolean canAttempt(long reconnectStartedMs, long nowMs) {
        return nowMs >= reconnectStartedMs && nowMs - reconnectStartedMs <= MAX_RECONNECT_MS;
    }
}
