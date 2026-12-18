package me.towdium.jecharacters.ui.theme;

/**
 * Smooth continuous easing and color interpolation helpers.
 * Follows OreWidget motion rules: smooth easing (no stepped animations) and reduced-motion support.
 */
public final class OreMotion {

    private OreMotion() {
    }

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float easeOutCubic(float t) {
        float inv = 1f - clamp01(t);
        return 1f - inv * inv * inv;
    }

    public static float approach(float current, float target, float dtSeconds, float speed, boolean reducedMotion) {
        if (reducedMotion || dtSeconds <= 0f) {
            return target;
        }
        float factor = 1f - (float) Math.exp(-speed * Math.min(dtSeconds, 0.1f));
        float next = current + (target - current) * factor;
        if (Math.abs(next - target) < 0.002f) {
            return target;
        }
        return next;
    }

    public static int lerpArgb(int c0, int c1, float t) {
        float k = clamp01(t);
        int a0 = (c0 >>> 24) & 0xFF;
        int r0 = (c0 >>> 16) & 0xFF;
        int g0 = (c0 >>> 8) & 0xFF;
        int b0 = c0 & 0xFF;

        int a1 = (c1 >>> 24) & 0xFF;
        int r1 = (c1 >>> 16) & 0xFF;
        int g1 = (c1 >>> 8) & 0xFF;
        int b1 = c1 & 0xFF;

        int a = Math.round(a0 + (a1 - a0) * k);
        int r = Math.round(r0 + (r1 - r0) * k);
        int g = Math.round(g0 + (g1 - g0) * k);
        int b = Math.round(b0 + (b1 - b0) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int argb, float alphaFactor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * clamp01(alphaFactor));
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
