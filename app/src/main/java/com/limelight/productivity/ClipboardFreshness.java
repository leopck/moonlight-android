package com.limelight.productivity;

/** Tracks which clipboard may contain newer user work. Thread-safe for JNI and UI callbacks. */
public final class ClipboardFreshness {
    private boolean phoneNewer = true;

    public synchronized boolean shouldSendPhoneClipboard() {
        return phoneNewer;
    }

    public synchronized void onPhoneClipboardChanged() {
        phoneNewer = true;
    }

    public synchronized void onHostClipboardReceived() {
        phoneNewer = false;
    }

    public synchronized void onPhoneClipboardSent() {
        phoneNewer = false;
    }

    public synchronized void onSessionStarted() {
        phoneNewer = true;
    }
}
