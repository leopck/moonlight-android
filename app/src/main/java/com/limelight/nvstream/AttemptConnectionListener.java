package com.limelight.nvstream;

/** Forwards callbacks only while the owning attempt is the current live attempt. */
final class AttemptConnectionListener implements NvConnectionListener {
    interface Owner {
        boolean isCurrent();
    }

    private final NvConnectionListener delegate;
    private final Owner owner;

    AttemptConnectionListener(NvConnectionListener delegate, Owner owner) {
        this.delegate = delegate;
        this.owner = owner;
    }

    private boolean isCurrent() {
        return owner.isCurrent();
    }

    @Override public void stageStarting(String stage) {
        if (isCurrent()) delegate.stageStarting(stage);
    }
    @Override public void stageComplete(String stage) {
        if (isCurrent()) delegate.stageComplete(stage);
    }
    @Override public void stageFailed(String stage, int portFlags, int errorCode) {
        if (isCurrent()) delegate.stageFailed(stage, portFlags, errorCode);
    }
    @Override public void connectionStarted() {
        if (isCurrent()) delegate.connectionStarted();
    }
    @Override public void connectionTerminated(int errorCode) {
        if (isCurrent()) delegate.connectionTerminated(errorCode);
    }
    @Override public void connectionStatusUpdate(int connectionStatus) {
        if (isCurrent()) delegate.connectionStatusUpdate(connectionStatus);
    }
    @Override public void displayMessage(String message) {
        if (isCurrent()) delegate.displayMessage(message);
    }
    @Override public void displayTransientMessage(String message) {
        if (isCurrent()) delegate.displayTransientMessage(message);
    }
    @Override public void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor) {
        if (isCurrent()) delegate.rumble(controllerNumber, lowFreqMotor, highFreqMotor);
    }
    @Override public void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger) {
        if (isCurrent()) delegate.rumbleTriggers(controllerNumber, leftTrigger, rightTrigger);
    }
    @Override public void setHdrMode(boolean enabled, byte[] hdrMetadata) {
        if (isCurrent()) delegate.setHdrMode(enabled, hdrMetadata);
    }
    @Override public void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz) {
        if (isCurrent()) delegate.setMotionEventState(controllerNumber, motionType, reportRateHz);
    }
    @Override public void setControllerLED(short controllerNumber, byte r, byte g, byte b) {
        if (isCurrent()) delegate.setControllerLED(controllerNumber, r, g, b);
    }
}
