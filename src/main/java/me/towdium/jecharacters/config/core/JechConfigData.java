package me.towdium.jecharacters.config.core;

import java.util.Objects;

/**
 * Immutable, self-validating snapshot of all scalar JECH configuration settings.
 * Shared across Fabric, Forge, NeoForge, and all Minecraft versions (1.16.5 - 26.3).
 */
public final class JechConfigData {

    public static final String THEME_DARK = "ore-dark";
    public static final String THEME_LIGHT = "ore-light";

    private static final JechConfigData DEFAULTS = new Builder().build();

    private final KeyboardPreset keyboard;
    private final boolean enableQuote;
    private final boolean enableChat;

    // Core fuzzy rules
    private final boolean enableFZh2z;
    private final boolean enableFSh2s;
    private final boolean enableFCh2c;
    private final boolean enableFAng2an;
    private final boolean enableFIng2in;
    private final boolean enableFEng2en;
    private final boolean enableFU2v;

    // Extended PhonIn fuzzy rules
    private final boolean enableFL2n;
    private final boolean enableFF2h;
    private final boolean enableFR2l;
    private final boolean enableFK2g;
    private final boolean enableFIang2ian;
    private final boolean enableFUang2uan;
    private final PolyphonePolicy polyphoneMode;

    // Custom Shuangpin selection
    private final boolean useCustomShuangpin;
    private final String activeCustomShuangpinId;

    // OreUI appearance preferences
    private final String uiThemeId;
    private final boolean uiReducedMotion;
    private final boolean uiSoundEnabled;

    // Utilities
    private final boolean enableVerbose;

    private JechConfigData(Builder b) {
        this.keyboard = b.keyboard != null ? b.keyboard : KeyboardPreset.QUANPIN;
        this.enableQuote = b.enableQuote;
        this.enableChat = b.enableChat;

        this.enableFZh2z = b.enableFZh2z;
        this.enableFSh2s = b.enableFSh2s;
        this.enableFCh2c = b.enableFCh2c;
        this.enableFAng2an = b.enableFAng2an;
        this.enableFIng2in = b.enableFIng2in;
        this.enableFEng2en = b.enableFEng2en;
        this.enableFU2v = b.enableFU2v;

        this.enableFL2n = b.enableFL2n;
        this.enableFF2h = b.enableFF2h;
        this.enableFR2l = b.enableFR2l;
        this.enableFK2g = b.enableFK2g;
        this.enableFIang2ian = b.enableFIang2ian;
        this.enableFUang2uan = b.enableFUang2uan;
        this.polyphoneMode = b.polyphoneMode != null ? b.polyphoneMode : PolyphonePolicy.ANY;

        String cleanId = b.activeCustomShuangpinId == null ? "" : b.activeCustomShuangpinId.trim();
        this.activeCustomShuangpinId = cleanId;
        this.useCustomShuangpin = b.useCustomShuangpin && !cleanId.isEmpty();

        this.uiThemeId = normalizeThemeId(b.uiThemeId);
        this.uiReducedMotion = b.uiReducedMotion;
        this.uiSoundEnabled = b.uiSoundEnabled;

        this.enableVerbose = b.enableVerbose;
    }

    public static JechConfigData defaults() {
        return DEFAULTS;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public static String normalizeThemeId(String raw) {
        if (raw == null) {
            return THEME_DARK;
        }
        String trimmed = raw.trim();
        if (THEME_LIGHT.equalsIgnoreCase(trimmed) || "light".equalsIgnoreCase(trimmed)) {
            return THEME_LIGHT;
        }
        return THEME_DARK;
    }

    public KeyboardPreset keyboard() { return keyboard; }
    public boolean enableQuote() { return enableQuote; }
    public boolean enableChat() { return enableChat; }

    public boolean enableFZh2z() { return enableFZh2z; }
    public boolean enableFSh2s() { return enableFSh2s; }
    public boolean enableFCh2c() { return enableFCh2c; }
    public boolean enableFAng2an() { return enableFAng2an; }
    public boolean enableFIng2in() { return enableFIng2in; }
    public boolean enableFEng2en() { return enableFEng2en; }
    public boolean enableFU2v() { return enableFU2v; }

    public boolean enableFL2n() { return enableFL2n; }
    public boolean enableFF2h() { return enableFF2h; }
    public boolean enableFR2l() { return enableFR2l; }
    public boolean enableFK2g() { return enableFK2g; }
    public boolean enableFIang2ian() { return enableFIang2ian; }
    public boolean enableFUang2uan() { return enableFUang2uan; }
    public PolyphonePolicy polyphoneMode() { return polyphoneMode; }

    public boolean useCustomShuangpin() { return useCustomShuangpin; }
    public String activeCustomShuangpinId() { return activeCustomShuangpinId; }

    public String uiThemeId() { return uiThemeId; }
    public boolean uiReducedMotion() { return uiReducedMotion; }
    public boolean uiSoundEnabled() { return uiSoundEnabled; }

    public boolean enableVerbose() { return enableVerbose; }

    /**
     * Checks whether all extended fields (introduced alongside PhonIn & OreUI) still match defaults.
     * Used during one-time migration from legacy {@code jecharacters-shuangpin.json}.
     */
    public boolean hasDefaultExtendedSettings() {
        return !enableFL2n
                && !enableFF2h
                && !enableFR2l
                && !enableFK2g
                && !enableFIang2ian
                && !enableFUang2uan
                && polyphoneMode == PolyphonePolicy.ANY
                && !useCustomShuangpin
                && activeCustomShuangpinId.isEmpty()
                && THEME_DARK.equals(uiThemeId)
                && !uiReducedMotion
                && uiSoundEnabled;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof JechConfigData)) return false;
        JechConfigData that = (JechConfigData) o;
        return enableQuote == that.enableQuote
                && enableChat == that.enableChat
                && enableFZh2z == that.enableFZh2z
                && enableFSh2s == that.enableFSh2s
                && enableFCh2c == that.enableFCh2c
                && enableFAng2an == that.enableFAng2an
                && enableFIng2in == that.enableFIng2in
                && enableFEng2en == that.enableFEng2en
                && enableFU2v == that.enableFU2v
                && enableFL2n == that.enableFL2n
                && enableFF2h == that.enableFF2h
                && enableFR2l == that.enableFR2l
                && enableFK2g == that.enableFK2g
                && enableFIang2ian == that.enableFIang2ian
                && enableFUang2uan == that.enableFUang2uan
                && useCustomShuangpin == that.useCustomShuangpin
                && uiReducedMotion == that.uiReducedMotion
                && uiSoundEnabled == that.uiSoundEnabled
                && enableVerbose == that.enableVerbose
                && keyboard == that.keyboard
                && polyphoneMode == that.polyphoneMode
                && Objects.equals(activeCustomShuangpinId, that.activeCustomShuangpinId)
                && Objects.equals(uiThemeId, that.uiThemeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                keyboard, enableQuote, enableChat,
                enableFZh2z, enableFSh2s, enableFCh2c, enableFAng2an, enableFIng2in, enableFEng2en, enableFU2v,
                enableFL2n, enableFF2h, enableFR2l, enableFK2g, enableFIang2ian, enableFUang2uan, polyphoneMode,
                useCustomShuangpin, activeCustomShuangpinId,
                uiThemeId, uiReducedMotion, uiSoundEnabled,
                enableVerbose
        );
    }

    @Override
    public String toString() {
        return "JechConfigData{keyboard=" + keyboard
                + ", customShuangpin=" + (useCustomShuangpin ? activeCustomShuangpinId : "off")
                + ", polyphone=" + polyphoneMode
                + ", theme=" + uiThemeId
                + ", verbose=" + enableVerbose + '}';
    }

    public static final class Builder {
        private KeyboardPreset keyboard = KeyboardPreset.QUANPIN;
        private boolean enableQuote = false;
        private boolean enableChat = true;

        private boolean enableFZh2z = true;
        private boolean enableFSh2s = true;
        private boolean enableFCh2c = true;
        private boolean enableFAng2an = true;
        private boolean enableFIng2in = true;
        private boolean enableFEng2en = true;
        private boolean enableFU2v = true;

        private boolean enableFL2n = false;
        private boolean enableFF2h = false;
        private boolean enableFR2l = false;
        private boolean enableFK2g = false;
        private boolean enableFIang2ian = false;
        private boolean enableFUang2uan = false;
        private PolyphonePolicy polyphoneMode = PolyphonePolicy.ANY;

        private boolean useCustomShuangpin = false;
        private String activeCustomShuangpinId = "";

        private String uiThemeId = THEME_DARK;
        private boolean uiReducedMotion = false;
        private boolean uiSoundEnabled = true;

        private boolean enableVerbose = false;

        public Builder() {
        }

        private Builder(JechConfigData src) {
            this.keyboard = src.keyboard;
            this.enableQuote = src.enableQuote;
            this.enableChat = src.enableChat;

            this.enableFZh2z = src.enableFZh2z;
            this.enableFSh2s = src.enableFSh2s;
            this.enableFCh2c = src.enableFCh2c;
            this.enableFAng2an = src.enableFAng2an;
            this.enableFIng2in = src.enableFIng2in;
            this.enableFEng2en = src.enableFEng2en;
            this.enableFU2v = src.enableFU2v;

            this.enableFL2n = src.enableFL2n;
            this.enableFF2h = src.enableFF2h;
            this.enableFR2l = src.enableFR2l;
            this.enableFK2g = src.enableFK2g;
            this.enableFIang2ian = src.enableFIang2ian;
            this.enableFUang2uan = src.enableFUang2uan;
            this.polyphoneMode = src.polyphoneMode;

            this.useCustomShuangpin = src.useCustomShuangpin;
            this.activeCustomShuangpinId = src.activeCustomShuangpinId;

            this.uiThemeId = src.uiThemeId;
            this.uiReducedMotion = src.uiReducedMotion;
            this.uiSoundEnabled = src.uiSoundEnabled;

            this.enableVerbose = src.enableVerbose;
        }

        public Builder keyboard(KeyboardPreset v) { this.keyboard = v; return this; }
        public Builder enableQuote(boolean v) { this.enableQuote = v; return this; }
        public Builder enableChat(boolean v) { this.enableChat = v; return this; }

        public Builder enableFZh2z(boolean v) { this.enableFZh2z = v; return this; }
        public Builder enableFSh2s(boolean v) { this.enableFSh2s = v; return this; }
        public Builder enableFCh2c(boolean v) { this.enableFCh2c = v; return this; }
        public Builder enableFAng2an(boolean v) { this.enableFAng2an = v; return this; }
        public Builder enableFIng2in(boolean v) { this.enableFIng2in = v; return this; }
        public Builder enableFEng2en(boolean v) { this.enableFEng2en = v; return this; }
        public Builder enableFU2v(boolean v) { this.enableFU2v = v; return this; }

        public Builder enableFL2n(boolean v) { this.enableFL2n = v; return this; }
        public Builder enableFF2h(boolean v) { this.enableFF2h = v; return this; }
        public Builder enableFR2l(boolean v) { this.enableFR2l = v; return this; }
        public Builder enableFK2g(boolean v) { this.enableFK2g = v; return this; }
        public Builder enableFIang2ian(boolean v) { this.enableFIang2ian = v; return this; }
        public Builder enableFUang2uan(boolean v) { this.enableFUang2uan = v; return this; }
        public Builder polyphoneMode(PolyphonePolicy v) { this.polyphoneMode = v; return this; }

        public Builder useCustomShuangpin(boolean v) { this.useCustomShuangpin = v; return this; }
        public Builder activeCustomShuangpinId(String v) { this.activeCustomShuangpinId = v; return this; }

        public Builder uiThemeId(String v) { this.uiThemeId = v; return this; }
        public Builder uiReducedMotion(boolean v) { this.uiReducedMotion = v; return this; }
        public Builder uiSoundEnabled(boolean v) { this.uiSoundEnabled = v; return this; }

        public Builder enableVerbose(boolean v) { this.enableVerbose = v; return this; }

        public JechConfigData build() {
            return new JechConfigData(this);
        }
    }
}
