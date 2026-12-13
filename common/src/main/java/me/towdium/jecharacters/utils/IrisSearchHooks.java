package me.towdium.jecharacters.utils;

public class IrisSearchHooks {

    private static final int PACK_TIER_CONTAINS = 2;
    private static final int PACK_TIER_EXACT = 16;
    private static final int OPTION_FLAG_CONTAINS = 1;

    public static int mergePackTier(int originalTier, String text, String query) {
        if (originalTier != 0 || text == null || query == null || query.isEmpty()) {
            return originalTier;
        }
        if (Match.equals(text, query)) {
            return PACK_TIER_EXACT | PACK_TIER_CONTAINS;
        }
        if (Match.contains(text, query)) {
            return PACK_TIER_CONTAINS;
        }
        return 0;
    }

    public static int mergeOptionFlags(int originalFlags, String text, String query) {
        if (originalFlags != 0 || text == null || query == null || query.isEmpty()) {
            return originalFlags;
        }
        return Match.contains(text, query) ? OPTION_FLAG_CONTAINS : 0;
    }
}
