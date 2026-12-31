package com.limelight.productivity;

public final class SessionStartPolicy {
    public boolean mayLaunch(boolean userInitiatedStart) {
        return userInitiatedStart;
    }

    public boolean shouldIncludeDisplay(boolean nvidiaServer) {
        // GameStream does not accept Sunshine's per-monitor query parameters.
        return !nvidiaServer;
    }
}
