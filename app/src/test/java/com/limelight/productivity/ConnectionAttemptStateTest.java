package com.limelight.productivity;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ConnectionAttemptStateTest {
    @Test
    public void httpStageStopDoesNotFreePermitBeforeStartThreadUnwinds() {
        ConnectionAttemptState state = new ConnectionAttemptState();
        state.onPermitAcquired();
        assertFalse(state.stopAndShouldReleaseNativePermit());
        assertFalse(state.canStartNative());
        assertTrue(state.releasePermit());
        assertFalse(state.releasePermit());
    }

    @Test
    public void stoppedAttemptCannotBeRevivedByAnotherStart() {
        ConnectionAttemptState oldAttempt = new ConnectionAttemptState();
        oldAttempt.onPermitAcquired();
        oldAttempt.stopAndShouldReleaseNativePermit();
        assertFalse(oldAttempt.canStartNative());

        ConnectionAttemptState newAttempt = new ConnectionAttemptState();
        newAttempt.onPermitAcquired();
        assertTrue(newAttempt.canStartNative());
        assertFalse(oldAttempt.canStartNative());
    }

    @Test
    public void nativeCompletionDuringStopIsRecordedBeforeRelease() {
        ConnectionAttemptState state = new ConnectionAttemptState();
        state.onPermitAcquired();
        assertFalse(state.stopAndShouldReleaseNativePermit());
        state.onNativeStarted();
        assertTrue(state.stopAndShouldReleaseNativePermit());
        assertFalse(state.releasePermit());
    }

    @Test
    public void nativeStopReleasesExactlyOnce() {
        ConnectionAttemptState state = new ConnectionAttemptState();
        state.onPermitAcquired();
        state.onNativeStarted();
        assertTrue(state.stopAndShouldReleaseNativePermit());
        assertFalse(state.stopAndShouldReleaseNativePermit());
        assertFalse(state.releasePermit());
    }
}
