package com.limelight.productivity;

public final class ZoomTransform {
    public static final float MAX_SCALE = 4f;
    private float scale = 1f;
    private float translationX;
    private float translationY;

    public void zoom(float detectorScale, float focusX, float focusY, int viewWidth, int viewHeight) {
        float oldScale = scale;
        scale = Math.max(1f, Math.min(MAX_SCALE, oldScale * detectorScale));
        float actual = scale / oldScale;
        translationX = focusX - (focusX - translationX) * actual;
        translationY = focusY - (focusY - translationY) * actual;
        clamp(viewWidth, viewHeight);
    }

    public void pan(float dx, float dy, int viewWidth, int viewHeight) {
        if (scale != 1f) {
            translationX += dx;
            translationY += dy;
            clamp(viewWidth, viewHeight);
        }
    }

    public float[] mapToPicture(float screenX, float screenY, int viewWidth, int viewHeight) {
        float x = (screenX - translationX) / scale;
        float y = (screenY - translationY) / scale;
        x = Math.max(0, Math.min(viewWidth, x));
        y = Math.max(0, Math.min(viewHeight, y));
        return new float[] { x, y };
    }

    public void reset() {
        scale = 1f;
        translationX = translationY = 0;
    }

    public float getScale() { return scale; }
    public float getTranslationX() { return translationX; }
    public float getTranslationY() { return translationY; }

    private void clamp(int width, int height) {
        translationX = Math.min(0, Math.max(width - width * scale, translationX));
        translationY = Math.min(0, Math.max(height - height * scale, translationY));
        if (scale == 1f) {
            translationX = translationY = 0;
        }
    }
}
