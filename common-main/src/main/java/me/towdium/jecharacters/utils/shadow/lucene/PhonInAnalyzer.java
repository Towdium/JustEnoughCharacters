package me.towdium.jecharacters.utils.shadow.lucene;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import java.io.IOException;
import java.util.Objects;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/**
 * Hot-reloadable Lucene {@link Analyzer} backed by {@link PhonInEngine}.
 */
public final class PhonInAnalyzer extends Analyzer {

    private final PhonInEngine engine;
    private final PhoneticTokenOptions options;

    public PhonInAnalyzer(PhonInEngine engine) {
        this(engine, PhoneticTokenOptions.forLuceneIndex());
    }

    public PhonInAnalyzer(PhonInEngine engine, PhoneticTokenOptions options) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.options = Objects.requireNonNull(options, "options");
    }

    public PhonInEngine engine() {
        return engine;
    }

    public PhoneticTokenOptions options() {
        return options;
    }

    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        PhonInTokenizer tok = new PhonInTokenizer(engine, options);
        return new TokenStreamComponents(tok, tok);
    }

    @Override
    protected TokenStream normalize(String fieldName, TokenStream in) {
        return new LowerCaseTokenFilter(in);
    }

    private static final class LowerCaseTokenFilter extends TokenFilter {
        private final CharTermAttribute termAttr = addAttribute(CharTermAttribute.class);

        LowerCaseTokenFilter(TokenStream input) {
            super(input);
        }

        @Override
        public boolean incrementToken() throws IOException {
            if (!input.incrementToken()) {
                return false;
            }
            char[] buf = termAttr.buffer();
            int len = termAttr.length();
            for (int i = 0; i < len; i++) {
                buf[i] = Character.toLowerCase(buf[i]);
            }
            return true;
        }
    }
}
