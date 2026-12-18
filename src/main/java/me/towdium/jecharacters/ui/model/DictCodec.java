package me.towdium.jecharacters.ui.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java TSV parser and serializer for custom single-character and multi-character phrase dictionaries.
 */
public final class DictCodec {

    private DictCodec() {
    }

    public static List<String> parseReadings(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) {
            return out;
        }
        String[] parts = raw.trim().split("[,;\\s]+");
        for (String p : parts) {
            String t = p.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    public static List<DictEntry> parseCharTsv(String tsv) {
        List<DictEntry> entries = new ArrayList<DictEntry>();
        if (tsv == null || tsv.trim().isEmpty()) {
            return entries;
        }
        String[] lines = tsv.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int tab = trimmed.indexOf('\t');
            String key;
            String rest;
            if (tab >= 0) {
                key = trimmed.substring(0, tab).trim();
                rest = trimmed.substring(tab + 1).trim();
            } else {
                int sp = trimmed.indexOf(' ');
                if (sp < 0) continue;
                key = trimmed.substring(0, sp).trim();
                rest = trimmed.substring(sp + 1).trim();
            }
            if (key.codePointCount(0, key.length()) != 1) {
                continue;
            }
            List<String> readings = parseReadings(rest);
            if (!readings.isEmpty()) {
                entries.add(new DictEntry(key, readings, false));
            }
        }
        return entries;
    }

    public static String serializeCharTsv(List<DictEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("# JECH Custom Single-Character Dictionary (TSV: char<TAB>reading1 reading2)\n");
        for (DictEntry e : entries) {
            if (e.builtin()) {
                continue;
            }
            sb.append(e.character()).append('\t').append(e.readingsJoined()).append('\n');
        }
        return sb.toString();
    }

    public static List<PhraseEntry> parsePhraseTsv(String tsv) {
        List<PhraseEntry> entries = new ArrayList<PhraseEntry>();
        if (tsv == null || tsv.trim().isEmpty()) {
            return entries;
        }
        String[] lines = tsv.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int tab = trimmed.indexOf('\t');
            String key;
            String rest;
            if (tab >= 0) {
                key = trimmed.substring(0, tab).trim();
                rest = trimmed.substring(tab + 1).trim();
            } else {
                int sp = trimmed.indexOf(' ');
                if (sp < 0) continue;
                key = trimmed.substring(0, sp).trim();
                rest = trimmed.substring(sp + 1).trim();
            }
            int cpCount = key.codePointCount(0, key.length());
            if (cpCount < 2) {
                continue;
            }
            List<String> readings = parseReadings(rest);
            if (readings.size() == cpCount) {
                entries.add(new PhraseEntry(key, readings, false));
            }
        }
        return entries;
    }

    public static String serializePhraseTsv(List<PhraseEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("# JECH Custom Phrase / Polyphone Dictionary (TSV: phrase<TAB>r1 r2 ...)\n");
        for (PhraseEntry e : entries) {
            if (e.builtin()) {
                continue;
            }
            sb.append(e.phrase()).append('\t').append(e.readingsJoined()).append('\n');
        }
        return sb.toString();
    }
}
