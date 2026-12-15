package me.towdium.jecharacters.utils.shadow.lucene;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.index.PhoneticIndexer;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;
import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionLengthAttribute;

/**
 * Lucene {@link TokenFilter} that expands tokens from any upstream {@link TokenStream}.
 */
public final class PhonInTokenFilter extends TokenFilter {

    private final PhonInEngine engine;
    private final PhoneticTokenOptions options;

    private final CharTermAttribute termAttr = addAttribute(CharTermAttribute.class);
    private final OffsetAttribute offsetAttr = addAttribute(OffsetAttribute.class);
    private final PositionIncrementAttribute posIncAttr =
            addAttribute(PositionIncrementAttribute.class);
    private final PositionLengthAttribute posLenAttr = addAttribute(PositionLengthAttribute.class);

    private final Queue<PhoneticToken> pending = new ArrayDeque<>();
    private PhonInSnapshot activeSnapshot;

    public PhonInTokenFilter(TokenStream input, PhonInEngine engine, PhoneticTokenOptions options) {
        super(input);
        this.engine = Objects.requireNonNull(engine, "engine");
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public boolean incrementToken() throws IOException {
        if (!pending.isEmpty()) {
            emit(pending.poll(), -1);
            return true;
        }
        while (input.incrementToken()) {
            String text = termAttr.toString();
            int baseStart = offsetAttr.startOffset();
            int upstreamPosInc = posIncAttr.getPositionIncrement();
            PhoneticIndexer.tokenize(text, baseStart, activeSnapshot, options, pending::add);
            if (!pending.isEmpty()) {
                emit(pending.poll(), upstreamPosInc);
                return true;
            }
        }
        return false;
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        pending.clear();
        activeSnapshot = engine.snapshot();
    }

    private void emit(PhoneticToken tok, int overridePosInc) {
        clearAttributes();
        termAttr.setEmpty().append(tok.term());
        offsetAttr.setOffset(tok.startOffset(), tok.endOffset());
        posIncAttr.setPositionIncrement(
                overridePosInc >= 0 ? overridePosInc : tok.positionIncrement());
        posLenAttr.setPositionLength(tok.positionLength());
    }
}
