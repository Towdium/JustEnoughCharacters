package me.towdium.jecharacters.utils.shadow.lucene;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.index.PhoneticIndexer;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionLengthAttribute;

/**
 * Lucene {@link Tokenizer} powered by {@link PhonInEngine} and {@link PhoneticIndexer}.
 */
public final class PhonInTokenizer extends Tokenizer {

    private final PhonInEngine engine;
    private final PhoneticTokenOptions options;

    private final CharTermAttribute termAttr = addAttribute(CharTermAttribute.class);
    private final OffsetAttribute offsetAttr = addAttribute(OffsetAttribute.class);
    private final PositionIncrementAttribute posIncAttr =
            addAttribute(PositionIncrementAttribute.class);
    private final PositionLengthAttribute posLenAttr = addAttribute(PositionLengthAttribute.class);

    private List<PhoneticToken> tokens;
    private int cursor;
    private int finalOffset;

    public PhonInTokenizer(PhonInEngine engine, PhoneticTokenOptions options) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public boolean incrementToken() throws IOException {
        clearAttributes();
        if (tokens == null) {
            String text = readAll();
            finalOffset = correctOffset(text.length());
            PhonInSnapshot snap = engine.snapshot();
            tokens = PhoneticIndexer.tokenize(text, snap, options);
            cursor = 0;
        }
        if (cursor >= tokens.size()) {
            return false;
        }
        PhoneticToken tok = tokens.get(cursor++);
        termAttr.setEmpty().append(tok.term());
        offsetAttr.setOffset(correctOffset(tok.startOffset()), correctOffset(tok.endOffset()));
        posIncAttr.setPositionIncrement(tok.positionIncrement());
        posLenAttr.setPositionLength(tok.positionLength());
        return true;
    }

    @Override
    public void end() throws IOException {
        super.end();
        offsetAttr.setOffset(finalOffset, finalOffset);
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        tokens = null;
        cursor = 0;
        finalOffset = 0;
    }

    private String readAll() throws IOException {
        StringBuilder sb = new StringBuilder(128);
        char[] buf = new char[1024];
        int n;
        while ((n = input.read(buf, 0, buf.length)) != -1) {
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }
}
