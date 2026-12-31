package com.limelight.productivity;

public final class QualityPolicy {
    public static final String AUTOMATIC = "automatic";
    public static final String WORK = "work";
    public static final String GAME = "game";
    public static final String MOBILE = "mobile";

    public static final class Values {
        public final int width;
        public final int height;
        public final int fps;
        public final int bitrateKbps;
        public final boolean mobileData;

        Values(int width, int height, int fps, int bitrateKbps, boolean mobileData) {
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.bitrateKbps = bitrateKbps;
            this.mobileData = mobileData;
        }
    }

    public Values resolve(String selection, boolean metered, int nativeWidth, int nativeHeight,
                          int gameWidth, int gameHeight, int gameFps, int gameBitrateKbps) {
        String preset = selection == null ? AUTOMATIC : selection;
        if (AUTOMATIC.equals(preset)) {
            preset = metered ? MOBILE : GAME;
        }
        switch (preset) {
            case WORK:
                if (nativeWidth <= 0 || nativeHeight <= 0) {
                    throw new IllegalArgumentException("Native resolution unavailable");
                }
                // Give fine text more bits instead of changing the host image.
                return new Values(nativeWidth, nativeHeight, 60,
                        Math.max(gameBitrateKbps, 30_000), false);
            case MOBILE:
                int width = Math.min(Math.max(gameWidth, 1280), 1920);
                int height = width == 1920 ? 1080 : 720;
                return new Values(width, height, Math.max(30, Math.min(gameFps, 60)), 8_000, true);
            case GAME:
                return new Values(gameWidth, gameHeight, gameFps, gameBitrateKbps, false);
            default:
                throw new IllegalArgumentException("Unknown quality preset");
        }
    }
}
