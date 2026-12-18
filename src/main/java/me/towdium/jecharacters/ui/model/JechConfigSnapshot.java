package me.towdium.jecharacters.ui.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Complete mutable draft configuration snapshot edited by the OreUI Config GUI.
 * Tracks keyboard mode, built-in and custom Shuangpin layouts, single-char & phrase dictionaries,
 * fuzzy rules, polyphone mode, general options, and UI preferences.
 */
public final class JechConfigSnapshot {

    public enum KeyboardMode {
        QUANPIN,
        SHUANGPIN,
        DAQIAN
    }

    public enum PolyphoneModeOption {
        ANY,
        PRECISE
    }

    // Keyboard & Shuangpin
    public KeyboardMode keyboardMode = KeyboardMode.QUANPIN;
    public String activeShuangpinId = "flypy";
    public final List<ShuangpinScheme> customShuangpinSchemes = new ArrayList<ShuangpinScheme>();

    // Standard fuzzy rules
    public boolean fuzzyZh2z = true;
    public boolean fuzzySh2s = true;
    public boolean fuzzyCh2c = true;
    public boolean fuzzyAng2an = true;
    public boolean fuzzyIng2in = true;
    public boolean fuzzyEng2en = true;
    public boolean fuzzyU2v = true;

    // Extended PhonIn fuzzy rules
    public boolean fuzzyL2n = false;
    public boolean fuzzyF2h = false;
    public boolean fuzzyR2l = false;
    public boolean fuzzyK2g = false;
    public boolean fuzzyIang2ian = false;
    public boolean fuzzyUang2uan = false;

    // Polyphone matching mode
    public PolyphoneModeOption polyphoneMode = PolyphoneModeOption.ANY;

    // General & Utilities
    public boolean enableQuote = false;
    public boolean enableChat = true;
    public boolean enableVerbose = false;

    // OreUI Preferences
    public String themeId = "ore-dark";
    public boolean reducedMotion = false;
    public boolean uiSoundEnabled = true;

    // Dictionaries (both single-char and multi-char phrases)
    public final List<DictEntry> charEntries = new ArrayList<DictEntry>();
    public final List<PhraseEntry> phraseEntries = new ArrayList<PhraseEntry>();

    public ShuangpinScheme resolveActiveShuangpin() {
        for (ShuangpinScheme s : customShuangpinSchemes) {
            if (s.id().equals(activeShuangpinId)) {
                return s;
            }
        }
        return ShuangpinScheme.findBuiltin(activeShuangpinId);
    }

    public List<ShuangpinScheme> allShuangpinSchemes(boolean includeAbc) {
        List<ShuangpinScheme> list = new ArrayList<ShuangpinScheme>();
        for (ShuangpinScheme s : ShuangpinScheme.builtinSchemes()) {
            if (!includeAbc && "abc".equals(s.id())) {
                continue;
            }
            list.add(s);
        }
        list.addAll(customShuangpinSchemes);
        return list;
    }

    public JechConfigSnapshot copy() {
        JechConfigSnapshot c = new JechConfigSnapshot();
        c.keyboardMode = this.keyboardMode;
        c.activeShuangpinId = this.activeShuangpinId;
        c.customShuangpinSchemes.addAll(this.customShuangpinSchemes);
        c.fuzzyZh2z = this.fuzzyZh2z;
        c.fuzzySh2s = this.fuzzySh2s;
        c.fuzzyCh2c = this.fuzzyCh2c;
        c.fuzzyAng2an = this.fuzzyAng2an;
        c.fuzzyIng2in = this.fuzzyIng2in;
        c.fuzzyEng2en = this.fuzzyEng2en;
        c.fuzzyU2v = this.fuzzyU2v;
        c.fuzzyL2n = this.fuzzyL2n;
        c.fuzzyF2h = this.fuzzyF2h;
        c.fuzzyR2l = this.fuzzyR2l;
        c.fuzzyK2g = this.fuzzyK2g;
        c.fuzzyIang2ian = this.fuzzyIang2ian;
        c.fuzzyUang2uan = this.fuzzyUang2uan;
        c.polyphoneMode = this.polyphoneMode;
        c.enableQuote = this.enableQuote;
        c.enableChat = this.enableChat;
        c.enableVerbose = this.enableVerbose;
        c.themeId = this.themeId;
        c.reducedMotion = this.reducedMotion;
        c.uiSoundEnabled = this.uiSoundEnabled;
        c.charEntries.addAll(this.charEntries);
        c.phraseEntries.addAll(this.phraseEntries);
        return c;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof JechConfigSnapshot)) return false;
        JechConfigSnapshot other = (JechConfigSnapshot) o;
        return fuzzyZh2z == other.fuzzyZh2z
                && fuzzySh2s == other.fuzzySh2s
                && fuzzyCh2c == other.fuzzyCh2c
                && fuzzyAng2an == other.fuzzyAng2an
                && fuzzyIng2in == other.fuzzyIng2in
                && fuzzyEng2en == other.fuzzyEng2en
                && fuzzyU2v == other.fuzzyU2v
                && fuzzyL2n == other.fuzzyL2n
                && fuzzyF2h == other.fuzzyF2h
                && fuzzyR2l == other.fuzzyR2l
                && fuzzyK2g == other.fuzzyK2g
                && fuzzyIang2ian == other.fuzzyIang2ian
                && fuzzyUang2uan == other.fuzzyUang2uan
                && enableQuote == other.enableQuote
                && enableChat == other.enableChat
                && enableVerbose == other.enableVerbose
                && reducedMotion == other.reducedMotion
                && uiSoundEnabled == other.uiSoundEnabled
                && keyboardMode == other.keyboardMode
                && Objects.equals(activeShuangpinId, other.activeShuangpinId)
                && polyphoneMode == other.polyphoneMode
                && Objects.equals(themeId, other.themeId)
                && customShuangpinSchemes.equals(other.customShuangpinSchemes)
                && charEntries.equals(other.charEntries)
                && phraseEntries.equals(other.phraseEntries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                keyboardMode, activeShuangpinId, customShuangpinSchemes,
                fuzzyZh2z, fuzzySh2s, fuzzyCh2c, fuzzyAng2an, fuzzyIng2in, fuzzyEng2en, fuzzyU2v,
                fuzzyL2n, fuzzyF2h, fuzzyR2l, fuzzyK2g, fuzzyIang2ian, fuzzyUang2uan,
                polyphoneMode, enableQuote, enableChat, enableVerbose,
                themeId, reducedMotion, uiSoundEnabled, charEntries, phraseEntries
        );
    }
}
