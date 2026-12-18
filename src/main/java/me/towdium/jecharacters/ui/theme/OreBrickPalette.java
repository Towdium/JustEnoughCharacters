package me.towdium.jecharacters.ui.theme;

/**
 * Exact OreUI 3D brick material palette ported from vfyjxf/OreWidget themes.ts.
 */
public final class OreBrickPalette {

    public final int border;
    public final int face;
    public final int rim;
    public final int lipMid;
    public final int lipDeep;
    public final int faceHover;
    public final int rimHover;
    public final int lipMidHover;
    public final int lipDeepHover;
    public final int faceActive;
    public final int text;
    public final boolean textShadow;

    public OreBrickPalette(
            int border,
            int face,
            int rim,
            int lipMid,
            int lipDeep,
            int faceHover,
            int rimHover,
            int lipMidHover,
            int lipDeepHover,
            int faceActive,
            int text,
            boolean textShadow
    ) {
        this.border = border;
        this.face = face;
        this.rim = rim;
        this.lipMid = lipMid;
        this.lipDeep = lipDeep;
        this.faceHover = faceHover;
        this.rimHover = rimHover;
        this.lipMidHover = lipMidHover;
        this.lipDeepHover = lipDeepHover;
        this.faceActive = faceActive;
        this.text = text;
        this.textShadow = textShadow;
    }
}
