package com.limelight.productivity;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import java.util.Arrays;

public class RecoveryAddressPolicyTest {
    @Test
    public void triesLastWorkingThenManualLocalRemoteAndIpv6() {
        assertEquals(Arrays.asList("last:47989", "tailscale:47989", "lan:47989",
                        "public:47989", "v6:47989"),
                new RecoveryAddressPolicy().inRecoveryOrder("last:47989", "tailscale:47989",
                        "lan:47989", "public:47989", "v6:47989"));
    }

    @Test
    public void skipsNullsAndDuplicateEndpoints() {
        assertEquals(Arrays.asList("home:47989", "tail:47989", "v6:47989"),
                new RecoveryAddressPolicy().inRecoveryOrder("home:47989", "home:47989",
                        null, "tail:47989", "v6:47989"));
    }
}
