package com.limelight.productivity;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SessionStartPolicyTest {
    private final SessionStartPolicy policy = new SessionStartPolicy();

    @Test
    public void recoveryMustNeverLaunchAnApplication() {
        assertFalse(policy.mayLaunch(false));
        assertTrue(policy.mayLaunch(true));
    }

    @Test
    public void onlySunshineReceivesPinnedDisplayQuery() {
        assertTrue(policy.shouldIncludeDisplay(false));
        assertFalse(policy.shouldIncludeDisplay(true));
    }
}
