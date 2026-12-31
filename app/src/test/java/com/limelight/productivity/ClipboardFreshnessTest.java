package com.limelight.productivity;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClipboardFreshnessTest {
    @Test
    public void sessionStartsPhoneNewerThenAnyHostTransferWins() {
        ClipboardFreshness state = new ClipboardFreshness();
        assertTrue(state.shouldSendPhoneClipboard());
        state.onHostClipboardReceived();
        assertFalse(state.shouldSendPhoneClipboard());
    }

    @Test
    public void sentClipboardIsNotOverwrittenAgainUntilLocalCopy() {
        ClipboardFreshness state = new ClipboardFreshness();
        state.onPhoneClipboardSent();
        assertFalse(state.shouldSendPhoneClipboard());
        state.onPhoneClipboardChanged();
        assertTrue(state.shouldSendPhoneClipboard());
        state.onPhoneClipboardSent();
        assertFalse(state.shouldSendPhoneClipboard());
    }

    @Test
    public void returningToSessionResetsDirectionWithoutRemoteEcho() {
        ClipboardFreshness state = new ClipboardFreshness();
        state.onHostClipboardReceived();
        assertFalse(state.shouldSendPhoneClipboard());
        state.onSessionStarted();
        assertTrue(state.shouldSendPhoneClipboard());
    }
}
