package me.towdium.jecharacters.utils.shadow.lucene;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.index.PhoneticIndexer;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenKind;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.index.PinyinSegmenter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.WildcardQuery;

/**
 * Builds phonetic-aware Lucene {@link Query} objects against one or more indexed fields.
 */
public final class PhonInQueryBuilder {

    private static final float EXACT_BOOST = 4.0f;
    private static final float PHRASE_BOOST = 3.0f;
    private static final float PHONETIC_BOOST = 2.0f;
    private static final float FUZZY_CANONICAL_BOOST = 1.8f;
    private static final float PREFIX_BOOST = 1.0f;

    private final PhonInEngine engine;
    private final boolean allowPrefix;

    public PhonInQueryBuilder(PhonInEngine engine) {
        this(engine, true);
    }

    public PhonInQueryBuilder(PhonInEngine engine, boolean allowPrefix) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.allowPrefix = allowPrefix;
    }

    public Query build(String field, String queryText) {
        return build(new String[] {field}, new float[] {1.0f}, queryText);
    }

    public Query build(String[] fields, float[] boosts, String queryText) {
        if (fields == null || fields.length == 0 || queryText == null) {
            return new MatchNoDocsQuery();
        }
        String trimmed = queryText.trim();
        if (trimmed.isEmpty()) {
            return new MatchNoDocsQuery();
        }
        PhonInSnapshot snap = engine.snapshot();
        String[] segments = trimmed.split("\\s+");
        BooleanQuery.Builder root = new BooleanQuery.Builder();

        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            Query segQuery = buildSegmentQuery(snap, fields, boosts, segment);
            if (segQuery != null) {
                root.add(segQuery, BooleanClause.Occur.MUST);
            }
        }
        BooleanQuery built = root.build();
        return built.clauses().isEmpty() ? new MatchNoDocsQuery() : built;
    }

    private Query buildSegmentQuery(
            PhonInSnapshot snap, String[] fields, float[] boosts, String segment) {
        String normalized = snap.normalizeQuery(segment);
        if (normalized.isEmpty()) {
            return null;
        }
        String lower = segment.toLowerCase(Locale.ROOT);
        List<QueryTerm> queryTerms = collectQueryTerms(snap, lower, normalized);
        List<List<String>> phrases = collectPhrases(snap, normalized);

        BooleanQuery.Builder acrossFields = new BooleanQuery.Builder();
        for (int f = 0; f < fields.length; f++) {
            String field = fields[f];
            float fieldBoost = (boosts != null && f < boosts.length) ? boosts[f] : 1.0f;
            BooleanQuery.Builder perField = new BooleanQuery.Builder();

            for (QueryTerm qt : queryTerms) {
                Query leaf =
                        qt.prefix
                                ? new WildcardQuery(new Term(field, qt.term + "*"))
                                : new TermQuery(new Term(field, qt.term));
                float totalBoost = qt.boost * fieldBoost;
                if (totalBoost != 1.0f) {
                    leaf = new BoostQuery(leaf, totalBoost);
                }
                perField.add(leaf, BooleanClause.Occur.SHOULD);
            }

            for (List<String> phrase : phrases) {
                Query pq = new PhraseQuery(field, phrase.toArray(new String[0]));
                float totalBoost = PHRASE_BOOST * fieldBoost;
                if (totalBoost != 1.0f) {
                    pq = new BoostQuery(pq, totalBoost);
                }
                perField.add(pq, BooleanClause.Occur.SHOULD);
            }

            BooleanQuery fq = perField.build();
            if (!fq.clauses().isEmpty()) {
                acrossFields.add(fq, BooleanClause.Occur.SHOULD);
            }
        }
        BooleanQuery out = acrossFields.build();
        return out.clauses().isEmpty() ? null : out;
    }

    private List<List<String>> collectPhrases(PhonInSnapshot snap, String normalized) {
        if (!isAsciiLike(normalized) || normalized.length() < 2) {
            return Collections.emptyList();
        }
        List<List<String>> phrases = new ArrayList<>();

        List<String> syllables = PinyinSegmenter.segment(normalized, snap);
        if (syllables.size() >= 2) {
            phrases.add(syllables);
            if (!snap.config().effectiveFuzzyRules().isEmpty()) {
                List<String> canonicals = new ArrayList<>(syllables.size());
                boolean diff = false;
                for (String s : syllables) {
                    String c = snap.canonicalizeSyllable(s);
                    canonicals.add(c);
                    if (!c.equals(s)) {
                        diff = true;
                    }
                }
                if (diff) {
                    phrases.add(canonicals);
                }
            }
        }

        if (normalized.length() >= 2
                && normalized.length() <= 12
                && isAllAsciiLetters(normalized)) {
            List<String> letters = new ArrayList<>(normalized.length());
            for (int i = 0; i < normalized.length(); i++) {
                letters.add(String.valueOf(normalized.charAt(i)));
            }
            phrases.add(letters);
        }
        return phrases;
    }

    private List<QueryTerm> collectQueryTerms(
            PhonInSnapshot snap, String lowerRaw, String normalized) {
        List<QueryTerm> out = new ArrayList<>();
        Set<String> seenExact = new LinkedHashSet<>();

        if (seenExact.add(normalized)) {
            out.add(new QueryTerm(normalized, EXACT_BOOST, false));
        }
        if (!lowerRaw.equals(normalized) && seenExact.add(lowerRaw)) {
            out.add(new QueryTerm(lowerRaw, EXACT_BOOST, false));
        }
        if (allowPrefix && normalized.length() >= 2 && isAsciiLike(normalized)) {
            out.add(new QueryTerm(normalized, PREFIX_BOOST, true));
        }

        if (isAsciiLike(normalized) && !snap.config().effectiveFuzzyRules().isEmpty()) {
            String canonical = snap.canonicalizeSyllable(normalized);
            if (canonical != null && !canonical.isEmpty() && seenExact.add(canonical)) {
                out.add(new QueryTerm(canonical, FUZZY_CANONICAL_BOOST, false));
                if (allowPrefix && canonical.length() >= 2) {
                    out.add(new QueryTerm(canonical, PREFIX_BOOST, true));
                }
            }
        }

        List<PhoneticToken> tokens =
                PhoneticIndexer.tokenize(lowerRaw, snap, PhoneticTokenOptions.forLuceneIndex());
        for (PhoneticToken tok : tokens) {
            if (tok.kind() == PhoneticTokenKind.ORIGINAL
                    || tok.kind() == PhoneticTokenKind.JOINED_PINYIN
                    || tok.kind() == PhoneticTokenKind.FUZZY_CANONICAL) {
                if (seenExact.add(tok.term())) {
                    float boost =
                            tok.kind() == PhoneticTokenKind.ORIGINAL ? EXACT_BOOST : PHONETIC_BOOST;
                    out.add(new QueryTerm(tok.term(), boost, false));
                }
            }
        }
        return out;
    }

    private static boolean isAsciiLike(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllAsciiLetters(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 'a' || c > 'z') {
                return false;
            }
        }
        return true;
    }

    private static final class QueryTerm {
        final String term;
        final float boost;
        final boolean prefix;

        QueryTerm(String term, float boost, boolean prefix) {
            this.term = term;
            this.boost = boost;
            this.prefix = prefix;
        }
    }
}
