package com.limelight.productivity;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NetworkTransitionPolicyTest {
    private final NetworkTransitionPolicy policy = new NetworkTransitionPolicy();

    @Test
    public void availableDifferentNonVpnNetworkRecovers() {
        assertTrue(policy.shouldRecover(true, false, false));
    }

    @Test
    public void sameNetworkDoesNothing() {
        assertFalse(policy.shouldRecover(false, false, false));
    }

    @Test
    public void eitherVpnRouteWaitsForStreamFailure() {
        assertFalse(policy.shouldRecover(true, true, false));
        assertFalse(policy.shouldRecover(true, false, true));
    }
}
