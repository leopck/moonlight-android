package com.limelight.productivity;

public final class NetworkTransitionPolicy {
    public boolean shouldRecover(boolean networkChanged, boolean streamUsesVpn,
                                 boolean availableNetworkUsesVpn) {
        return networkChanged && !streamUsesVpn && !availableNetworkUsesVpn;
    }
}
