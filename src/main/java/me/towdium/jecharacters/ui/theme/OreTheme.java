package me.towdium.jecharacters.ui.theme;

/**
 * Refined OreUI Dark (Obsidian Blueprint x Bedrock Emerald) and OreUI Light (Atelier Stone x Emerald)
 * palettes aligned with both vfyjxf/OreWidget and vfyjxf/CalculatorCirrus.
 */
public final class OreTheme {

    public enum Mode {
        DARK,
        LIGHT
    }

    public enum BrickTone {
        NEUTRAL,
        PRIMARY,
        ACCENT,
        REALMS,
        GOLD,
        DANGER,
        GHOST
    }

    public final String id;
    public final Mode mode;

    // Surfaces
    public final int bgPage;
    public final int bgPanel;
    public final int bgHeader;
    public final int bgFooter;
    public final int bgInset;
    public final int bgElevated;
    public final int bgBackdrop;

    // Borders & bevels
    public final int outerFrame;
    public final int ctrlBorder;
    public final int panelTopHi;
    public final int panelBotSh;
    public final int ruleColor;

    // Typography
    public final int ink;
    public final int inkSecondary;
    public final int muted;
    public final int inkInverse;

    // Brick palettes
    public final OreBrickPalette brickNeutral;
    public final OreBrickPalette brickPrimary;
    public final OreBrickPalette brickAccent;
    public final OreBrickPalette brickRealms;
    public final OreBrickPalette brickGold;
    public final OreBrickPalette brickDanger;

    // Switch track & thumb
    public final int trackOnBg;
    public final int trackOnBgHover;
    public final int trackOnTop;
    public final int trackOnBot;
    public final int trackOffBg;
    public final int trackOffBgHover;
    public final int trackOffTop;
    public final int trackOffBot;
    public final int trackOffGlyph;

    public final int thumbFace;
    public final int thumbRim;
    public final int thumbGripShadow;
    public final int thumbGripHighlight;
    public final int thumbLipMid;
    public final int thumbLipDeep;
    public final int thumbFaceHover;
    public final int thumbRimHover;

    // Accents & semantics
    public final int contourWhite;
    public final int ledOn;
    public final int ledOnHover;
    public final int accent;
    public final int accentSoft;
    public final int success;
    public final int warning;
    public final int danger;
    public final int info;
    public final int tabIndicator;

    // Input & Slot & Tooltip
    public final int inputBg;
    public final int inputTopShadow;
    public final int inputBottomLip;
    public final int slotBg;
    public final int slotBgHover;
    public final int slotShadow;
    public final int slotHighlight;
    public final int tooltipBg;
    public final int tooltipBorderOuter;
    public final int tooltipBorderInner;
    public final int tooltipText;

    private OreTheme(Builder b) {
        this.id = b.id;
        this.mode = b.mode;
        this.bgPage = b.bgPage;
        this.bgPanel = b.bgPanel;
        this.bgHeader = b.bgHeader;
        this.bgFooter = b.bgFooter;
        this.bgInset = b.bgInset;
        this.bgElevated = b.bgElevated;
        this.bgBackdrop = b.bgBackdrop;
        this.outerFrame = b.outerFrame;
        this.ctrlBorder = b.ctrlBorder;
        this.panelTopHi = b.panelTopHi;
        this.panelBotSh = b.panelBotSh;
        this.ruleColor = b.ruleColor;
        this.ink = b.ink;
        this.inkSecondary = b.inkSecondary;
        this.muted = b.muted;
        this.inkInverse = b.inkInverse;
        this.brickNeutral = b.brickNeutral;
        this.brickPrimary = b.brickPrimary;
        this.brickAccent = b.brickAccent;
        this.brickRealms = b.brickRealms;
        this.brickGold = b.brickGold;
        this.brickDanger = b.brickDanger;
        this.trackOnBg = b.trackOnBg;
        this.trackOnBgHover = b.trackOnBgHover;
        this.trackOnTop = b.trackOnTop;
        this.trackOnBot = b.trackOnBot;
        this.trackOffBg = b.trackOffBg;
        this.trackOffBgHover = b.trackOffBgHover;
        this.trackOffTop = b.trackOffTop;
        this.trackOffBot = b.trackOffBot;
        this.trackOffGlyph = b.trackOffGlyph;
        this.thumbFace = b.thumbFace;
        this.thumbRim = b.thumbRim;
        this.thumbGripShadow = b.thumbGripShadow;
        this.thumbGripHighlight = b.thumbGripHighlight;
        this.thumbLipMid = b.thumbLipMid;
        this.thumbLipDeep = b.thumbLipDeep;
        this.thumbFaceHover = b.thumbFaceHover;
        this.thumbRimHover = b.thumbRimHover;
        this.contourWhite = b.contourWhite;
        this.ledOn = b.ledOn;
        this.ledOnHover = b.ledOnHover;
        this.accent = b.accent;
        this.accentSoft = b.accentSoft;
        this.success = b.success;
        this.warning = b.warning;
        this.danger = b.danger;
        this.info = b.info;
        this.tabIndicator = b.tabIndicator;
        this.inputBg = b.inputBg;
        this.inputTopShadow = b.inputTopShadow;
        this.inputBottomLip = b.inputBottomLip;
        this.slotBg = b.slotBg;
        this.slotBgHover = b.slotBgHover;
        this.slotShadow = b.slotShadow;
        this.slotHighlight = b.slotHighlight;
        this.tooltipBg = b.tooltipBg;
        this.tooltipBorderOuter = b.tooltipBorderOuter;
        this.tooltipBorderInner = b.tooltipBorderInner;
        this.tooltipText = b.tooltipText;
    }

    public boolean isDark() {
        return mode == Mode.DARK;
    }

    public OreBrickPalette palette(BrickTone tone) {
        switch (tone) {
            case PRIMARY:
                return brickPrimary;
            case ACCENT:
                return brickAccent;
            case REALMS:
                return brickRealms;
            case GOLD:
                return brickGold;
            case DANGER:
                return brickDanger;
            case NEUTRAL:
            case GHOST:
            default:
                return brickNeutral;
        }
    }

    public static final OreTheme DARK = createDark();
    public static final OreTheme LIGHT = createLight();

    public static OreTheme byId(String id) {
        return "ore-light".equalsIgnoreCase(id) ? LIGHT : DARK;
    }

    private static OreTheme createDark() {
        Builder b = new Builder("ore-dark", Mode.DARK);
        // Obsidian Blueprint slate hierarchy (CalculatorCirrus + OreWidget Dark)
        b.bgPage = 0xFF1E232D;
        b.bgPanel = 0xFF292F3B;
        b.bgHeader = 0xFF292F3B;
        b.bgFooter = 0xFF232833;
        b.bgInset = 0xFF222834;
        b.bgElevated = 0xFF343B4A;
        b.bgBackdrop = 0xB80D1016;

        b.outerFrame = 0xFF0E1117;
        b.ctrlBorder = 0xFF0E1117;
        b.panelTopHi = 0xFF3E4759;
        b.panelBotSh = 0xFF1B1F29;
        b.ruleColor = 0xFF434C5E;

        b.ink = 0xFFF2F5FA;
        b.inkSecondary = 0xFFC9D3E0;
        b.muted = 0xFF9BA8BC;
        b.inkInverse = 0xFF141820;

        b.brickNeutral = new OreBrickPalette(
                0xFF0E1117, 0xFF434C5E, 0xFF6F7D99, 0xFF2B3240, 0xFF1B1F29,
                0xFF4F5A70, 0xFF8494B3, 0xFF333B4C, 0xFF212631, 0xFF29303E,
                0xFFF2F5FA, true
        );
        b.brickPrimary = new OreBrickPalette(
                0xFF12290C, 0xFF3C8527, 0xFF68BD4F, 0xFF245716, 0xFF183B0E,
                0xFF499E30, 0xFF8AE070, 0xFF2E6B1D, 0xFF1F4A13, 0xFF245716,
                0xFFFFFFFF, true
        );
        b.brickAccent = new OreBrickPalette(
                0xFF0D213B, 0xFF2264BA, 0xFF5BA0F5, 0xFF12396E, 0xFF0E2B54,
                0xFF2A72CE, 0xFF72B2FF, 0xFF164585, 0xFF113566, 0xFF194B8C,
                0xFFFFFFFF, true
        );
        b.brickRealms = new OreBrickPalette(
                0xFF1C0E38, 0xFF7342C9, 0xFFB085FA, 0xFF4C268F, 0xFF331766,
                0xFF8452DB, 0xFFCCA8FF, 0xFF5B31A6, 0xFF401E7D, 0xFF4C268F,
                0xFFFFFFFF, true
        );
        b.brickGold = new OreBrickPalette(
                0xFF3D2707, 0xFFD49A24, 0xFFFFE07D, 0xFF966812, 0xFF6B480A,
                0xFFE6AC32, 0xFFFFEDA8, 0xFFAD7A18, 0xFF7D550D, 0xFF966812,
                0xFF1E1406, false
        );
        b.brickDanger = new OreBrickPalette(
                0xFF2B0B0D, 0xFFB82E35, 0xFFE86B70, 0xFF7F1D22, 0xFF5C1216,
                0xFFCE3A42, 0xFFFF9499, 0xFF942429, 0xFF6E181D, 0xFF7F1D22,
                0xFFFFFFFF, true
        );

        b.trackOnBg = 0xFF3C8527;
        b.trackOnBgHover = 0xFF499E30;
        b.trackOnTop = 0xFF1E4A12;
        b.trackOnBot = 0xFF5BB542;
        b.trackOffBg = 0xFF262C38;
        b.trackOffBgHover = 0xFF333B4C;
        b.trackOffTop = 0xFF141821;
        b.trackOffBot = 0xFF434C5E;
        b.trackOffGlyph = 0xFFB8C4D6;

        b.thumbFace = 0xFF5A657A;
        b.thumbRim = 0xFF8FA0BD;
        b.thumbGripShadow = 0xFF313847;
        b.thumbGripHighlight = 0xFF8494B3;
        b.thumbLipMid = 0xFF353D4D;
        b.thumbLipDeep = 0xFF212631;
        b.thumbFaceHover = 0xFF6F7D99;
        b.thumbRimHover = 0xFFB6C5DF;

        b.contourWhite = 0xFFE8EEF7;
        b.ledOn = 0xFF5EC268;
        b.ledOnHover = 0xFF82F28D;
        b.accent = 0xFF52A535;
        b.accentSoft = 0x3363BCFC;
        b.success = 0xFF56DB8B;
        b.warning = 0xFFF6BD4B;
        b.danger = 0xFFFF7A82;
        b.info = 0xFF63BCFC;
        b.tabIndicator = 0xFFFFFFFF;

        b.inputBg = 0xFF222834;
        b.inputTopShadow = 0xFF141821;
        b.inputBottomLip = 0xFF3A4252;
        b.slotBg = 0xFF242A36;
        b.slotBgHover = 0xFF3F485A;
        b.slotShadow = 0xFF151921;
        b.slotHighlight = 0xFF3D4556;
        b.tooltipBg = 0xF2151923;
        b.tooltipBorderOuter = 0xFF0A0D14;
        b.tooltipBorderInner = 0xFF4A6B96;
        b.tooltipText = 0xFFF2F5FA;
        return new OreTheme(b);
    }

    private static OreTheme createLight() {
        Builder b = new Builder("ore-light", Mode.LIGHT);
        b.bgPage = 0xFFC8CFD9;
        b.bgPanel = 0xFFD6DBE4;
        b.bgHeader = 0xFFD6DBE4;
        b.bgFooter = 0xFFCED4DE;
        b.bgInset = 0xFFB9C1CE;
        b.bgElevated = 0xFFE7EBF1;
        b.bgBackdrop = 0x70181C24;

        b.outerFrame = 0xFF646B78;
        b.ctrlBorder = 0xFF646B78;
        b.panelTopHi = 0xFFF4F7FB;
        b.panelBotSh = 0xFFA6AEBC;
        b.ruleColor = 0xFF9AA3B2;

        b.ink = 0xFF141820;
        b.inkSecondary = 0xFF343C4A;
        b.muted = 0xFF525C6E;
        b.inkInverse = 0xFFF2F5FA;

        b.brickNeutral = new OreBrickPalette(
                0xFF646B78, 0xFFE2E6EE, 0xFFFFFFFF, 0xFFB0B7C4, 0xFF929AA8,
                0xFFEDF1F7, 0xFFFFFFFF, 0xFFBDC4D1, 0xFF9FA7B5, 0xFFC7CEDB,
                0xFF141820, false
        );
        b.brickPrimary = new OreBrickPalette(
                0xFF2D6120, 0xFF408C2A, 0xFF76D660, 0xFF2E691E, 0xFF235216,
                0xFF4CA333, 0xFF94EB80, 0xFF367824, 0xFF295E1B, 0xFF2E691E,
                0xFFFFFFFF, true
        );
        b.brickAccent = new OreBrickPalette(
                0xFF1A4B85, 0xFF276EC2, 0xFF6EB0F5, 0xFF1B508F, 0xFF143C6E,
                0xFF327ED6, 0xFF8CC4FF, 0xFF215CA3, 0xFF18467D, 0xFF1E5596,
                0xFFFFFFFF, true
        );
        b.brickRealms = new OreBrickPalette(
                0xFF4D2B8C, 0xFF7848CE, 0xFFB790FC, 0xFF5830A1, 0xFF42227A,
                0xFF8757DC, 0xFFD0AEFF, 0xFF663BB5, 0xFF4E2A8F, 0xFF5830A1,
                0xFFFFFFFF, true
        );
        b.brickGold = new OreBrickPalette(
                0xFF8A6014, 0xFFDBA32C, 0xFFFFE38A, 0xFFAE7A1B, 0xFF8C6012,
                0xFFE8B138, 0xFFFFF0B3, 0xFFBE8722, 0xFF996A16, 0xFFAE7A1B,
                0xFF2B1D07, false
        );
        b.brickDanger = new OreBrickPalette(
                0xFF7E2429, 0xFFC2383F, 0xFFEE7B80, 0xFF94282E, 0xFF741E23,
                0xFFD4444C, 0xFFFF9EA3, 0xFFA63037, 0xFF852429, 0xFF94282E,
                0xFFFFFFFF, true
        );

        b.trackOnBg = 0xFF408C2A;
        b.trackOnBgHover = 0xFF4CA333;
        b.trackOnTop = 0xFF295C1B;
        b.trackOnBot = 0xFF61BA48;
        b.trackOffBg = 0xFF9AA3B2;
        b.trackOffBgHover = 0xFFAAB3C2;
        b.trackOffTop = 0xFF737C8C;
        b.trackOffBot = 0xFFB5BDC9;
        b.trackOffGlyph = 0xFFF2F5FA;

        b.thumbFace = 0xFFF2F5FA;
        b.thumbRim = 0xFFFFFFFF;
        b.thumbGripShadow = 0xFFA6AEBC;
        b.thumbGripHighlight = 0xFFFFFFFF;
        b.thumbLipMid = 0xFFA6AEBC;
        b.thumbLipDeep = 0xFF8890A0;
        b.thumbFaceHover = 0xFFFFFFFF;
        b.thumbRimHover = 0xFFFFFFFF;

        b.contourWhite = 0xFF1A6ED8;
        b.ledOn = 0xFF357A22;
        b.ledOnHover = 0xFF5CE046;
        b.accent = 0xFF317520;
        b.accentSoft = 0x261A6ED8;
        b.success = 0xFF1F7A2E;
        b.warning = 0xFFBD6200;
        b.danger = 0xFFC62828;
        b.info = 0xFF1A6ED8;
        b.tabIndicator = 0xFFFFFFFF;

        b.inputBg = 0xFFF2F5FA;
        b.inputTopShadow = 0xFFC5CCD8;
        b.inputBottomLip = 0xFFFFFFFF;
        b.slotBg = 0xFFC5C9D1;
        b.slotBgHover = 0xFFD9E1EE;
        b.slotShadow = 0xFF9096A2;
        b.slotHighlight = 0xFFF4F7FB;
        b.tooltipBg = 0xF51A202C;
        b.tooltipBorderOuter = 0xFF0E1117;
        b.tooltipBorderInner = 0xFF63BCFC;
        b.tooltipText = 0xFFF2F5FA;
        return new OreTheme(b);
    }

    private static final class Builder {
        final String id;
        final Mode mode;
        int bgPage, bgPanel, bgHeader, bgFooter, bgInset, bgElevated, bgBackdrop;
        int outerFrame, ctrlBorder, panelTopHi, panelBotSh, ruleColor;
        int ink, inkSecondary, muted, inkInverse;
        OreBrickPalette brickNeutral, brickPrimary, brickAccent, brickRealms, brickGold, brickDanger;
        int trackOnBg, trackOnBgHover, trackOnTop, trackOnBot;
        int trackOffBg, trackOffBgHover, trackOffTop, trackOffBot, trackOffGlyph;
        int thumbFace, thumbRim, thumbGripShadow, thumbGripHighlight, thumbLipMid, thumbLipDeep, thumbFaceHover, thumbRimHover;
        int contourWhite, ledOn, ledOnHover, accent, accentSoft, success, warning, danger, info, tabIndicator;
        int inputBg, inputTopShadow, inputBottomLip, slotBg, slotBgHover, slotShadow, slotHighlight;
        int tooltipBg, tooltipBorderOuter, tooltipBorderInner, tooltipText;

        Builder(String id, Mode mode) {
            this.id = id;
            this.mode = mode;
        }
    }
}
