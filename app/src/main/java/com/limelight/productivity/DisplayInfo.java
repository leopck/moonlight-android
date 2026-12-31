package com.limelight.productivity;

import java.util.Locale;

public final class DisplayInfo {
    public final String name;
    public final String friendlyName;
    public final int x;
    public final int y;
    public final int width;
    public final int height;
    public final boolean primary;
    public final int desktopX;
    public final int desktopY;
    public final int desktopWidth;
    public final int desktopHeight;

    public DisplayInfo(String name, String friendlyName, int x, int y, int width, int height,
                       boolean primary, int desktopX, int desktopY,
                       int desktopWidth, int desktopHeight) {
        if (name == null || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid display geometry");
        }
        this.name = name;
        this.friendlyName = friendlyName == null || friendlyName.isEmpty() ? name : friendlyName;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.primary = primary;
        this.desktopX = desktopX;
        this.desktopY = desktopY;
        this.desktopWidth = desktopWidth;
        this.desktopHeight = desktopHeight;
    }

    public DisplayInfo withDesktop(int desktopX, int desktopY, int desktopWidth, int desktopHeight) {
        if (desktopWidth <= 0 || desktopHeight <= 0) {
            throw new IllegalArgumentException("Invalid virtual desktop");
        }
        return new DisplayInfo(name, friendlyName, x, y, width, height, primary,
                desktopX, desktopY, desktopWidth, desktopHeight);
    }

    // Pinned Sunshine sessions use the virtual desktop as their absolute-mouse
    // reference. listDisplay alone does not enable this mapping.
    public int[] mapMouse(double localX, double localY, int referenceWidth, int referenceHeight) {
        if (desktopWidth <= 0 || desktopHeight <= 0 || referenceWidth <= 0 || referenceHeight <= 0) {
            throw new IllegalArgumentException("Invalid mouse reference size");
        }
        int hostX = x - desktopX + (int) Math.round(localX * width / referenceWidth);
        int hostY = y - desktopY + (int) Math.round(localY * height / referenceHeight);
        hostX = Math.max(0, Math.min(desktopWidth, hostX));
        hostY = Math.max(0, Math.min(desktopHeight, hostY));
        return new int[] { hostX, hostY };
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s (%dx%d)", friendlyName, width, height);
    }
}
