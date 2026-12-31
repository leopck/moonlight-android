package com.limelight.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReconnectPolicyTest {
    private final ReconnectPolicy policy = new ReconnectPolicy();

    @Test
    public void usesSpecifiedBackoffThenTenSecondInterval() {
        long[] expected = { 0, 1000, 2000, 4000, 8000, 10000, 10000 };
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], policy.delayBeforeAttempt(i));
        }
    }

    @Test
    public void unexpectedNetworkFailuresRetryForTwoMinutes() {
        assertTrue(policy.shouldRetry(-1, false, false));
        assertTrue(policy.canAttempt(1000, 121000));
        assertFalse(policy.canAttempt(1000, 121001));
    }

    @Test
    public void foregroundRestartGetsFreshWindowAndBackoff() {
        policy.begin(1_000);
        assertEquals(-1, policy.nextDelay(122_001));
        policy.begin(500_000);
        assertEquals(1_000, policy.nextDelay(501_000));
        assertEquals(2_000, policy.nextDelay(502_000));
        assertTrue(policy.canAttempt(620_000));
        assertFalse(policy.canAttempt(620_001));
    }

    @Test
    public void userHostAndPairingEndingsNeverRetry() {
        assertFalse(policy.shouldRetry(-1, true, false));
        assertFalse(policy.shouldRetry(0, false, false));
        assertFalse(policy.shouldRetry(-1, false, true));
        assertFalse(policy.shouldRetry(403, false, false));
    }
}
