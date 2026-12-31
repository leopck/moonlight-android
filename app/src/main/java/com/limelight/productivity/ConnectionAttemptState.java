package com.limelight.productivity;

/** Mutable state owned by exactly one connection start thread. */
public final class ConnectionAttemptState {
    private boolean stopped;
    private boolean nativeStarted;
    private boolean permitHeld;

    public synchronized boolean isStopped() {
        return stopped;
    }

    public synchronized boolean canStartNative() {
        return !stopped;
    }

    /** Stop does not release an HTTP-stage permit; its start thread must unwind first. */
    public synchronized boolean stopAndShouldReleaseNativePermit() {
        stopped = true;
        if (nativeStarted && permitHeld) {
            permitHeld = false;
            return true;
        }
        return false;
    }

    public synchronized void onNativeStarted() {
        // Stop may be waiting for the native-start lock. Recording completion
        // lets that stop release the permit after LiStopConnection() returns.
        nativeStarted = true;
    }

    public synchronized void onPermitAcquired() {
        // acquire() transferred ownership before this bookkeeping. If stop just
        // landed, the finally path still has to return that owned permit.
        permitHeld = true;
    }

    /** Used by the owning start thread on every unsuccessful exit. */
    public synchronized boolean releasePermit() {
        if (!permitHeld) {
            return false;
        }
        permitHeld = false;
        return true;
    }
}
