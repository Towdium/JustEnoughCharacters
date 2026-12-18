package me.towdium.jecharacters.ui.render;

import me.towdium.jecharacters.ui.core.Rect;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;

/**
 * Dual-pass, layer-and-scissor-grouped command batcher.
 *
 * <p>All solid rectangles (sampled from {@link SpriteId#WHITE} inside the runtime atlas) and
 * all textured sprites share one atlas texture. Within each {@link RenderLayer} and contiguous
 * scissor region, quads are merged into a single {@link QuadBatch} followed by a single
 * {@link TextBatch}, dramatically reducing GPU draw calls and state switches.</p>
 */
public final class RenderBatcher {

    private final EnumMap<RenderLayer, List<ScissorGroup>> layerGroups =
            new EnumMap<RenderLayer, List<ScissorGroup>>(RenderLayer.class);

    public RenderBatcher() {
        for (RenderLayer layer : RenderLayer.values()) {
            layerGroups.put(layer, new ArrayList<ScissorGroup>());
        }
    }

    public void clear() {
        for (List<ScissorGroup> groups : layerGroups.values()) {
            groups.clear();
        }
    }

    public void emitQuad(
            RenderLayer layer,
            @Nullable Rect scissor,
            float x0, float y0, float x1, float y1,
            float u0, float v0, float u1, float v1,
            int argbTopLeft, int argbBottomLeft, int argbBottomRight, int argbTopRight
    ) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        if (((argbTopLeft | argbBottomLeft | argbBottomRight | argbTopRight) >>> 24) == 0) {
            return;
        }
        ScissorGroup group = currentGroup(layer, scissor);
        group.quads.add(new AtlasQuad(
                x0, y0, x1, y1,
                u0, v0, u1, v1,
                argbTopLeft, argbBottomLeft, argbBottomRight, argbTopRight
        ));
    }

    public void emitText(
            RenderLayer layer,
            @Nullable Rect scissor,
            int x,
            int y,
            String text,
            int argb,
            boolean shadow
    ) {
        if (text == null || text.isEmpty() || (argb >>> 24) == 0) {
            return;
        }
        ScissorGroup group = currentGroup(layer, scissor);
        group.texts.add(new TextDraw(x, y, text, argb, shadow));
    }

    private ScissorGroup currentGroup(RenderLayer layer, @Nullable Rect scissor) {
        List<ScissorGroup> list = layerGroups.get(layer);
        if (!list.isEmpty()) {
            ScissorGroup last = list.get(list.size() - 1);
            if (Objects.equals(last.scissor, scissor)) {
                return last;
            }
        }
        ScissorGroup created = new ScissorGroup(scissor);
        list.add(created);
        return created;
    }

    public CompiledFrame compile() {
        List<Command> commands = new ArrayList<Command>();
        int quadCount = 0;
        int textCount = 0;
        int quadBatchCount = 0;
        int textBatchCount = 0;
        int scissorCount = 0;

        for (RenderLayer layer : RenderLayer.values()) {
            List<ScissorGroup> groups = layerGroups.get(layer);
            for (ScissorGroup group : groups) {
                if (group.quads.isEmpty() && group.texts.isEmpty()) {
                    continue;
                }
                boolean hasScissor = group.scissor != null;
                if (hasScissor) {
                    commands.add(new PushScissorCommand(group.scissor));
                    scissorCount++;
                }
                if (!group.quads.isEmpty()) {
                    commands.add(new QuadBatchCommand(Collections.unmodifiableList(new ArrayList<AtlasQuad>(group.quads))));
                    quadCount += group.quads.size();
                    quadBatchCount++;
                }
                if (!group.texts.isEmpty()) {
                    commands.add(new TextBatchCommand(Collections.unmodifiableList(new ArrayList<TextDraw>(group.texts))));
                    textCount += group.texts.size();
                    textBatchCount++;
                }
                if (hasScissor) {
                    commands.add(PopScissorCommand.INSTANCE);
                }
            }
        }

        RenderStats stats = new RenderStats(quadCount, textCount, quadBatchCount, textBatchCount, scissorCount);
        return new CompiledFrame(Collections.unmodifiableList(commands), stats);
    }

    private static final class ScissorGroup {
        @Nullable
        final Rect scissor;
        final List<AtlasQuad> quads = new ArrayList<AtlasQuad>();
        final List<TextDraw> texts = new ArrayList<TextDraw>();

        ScissorGroup(@Nullable Rect scissor) {
            this.scissor = scissor;
        }
    }

    public interface Command {
    }

    public static final class PushScissorCommand implements Command {
        private final Rect rect;

        public PushScissorCommand(Rect rect) {
            this.rect = rect;
        }

        public Rect rect() {
            return rect;
        }
    }

    public static final class PopScissorCommand implements Command {
        public static final PopScissorCommand INSTANCE = new PopScissorCommand();

        private PopScissorCommand() {
        }
    }

    public static final class QuadBatchCommand implements Command {
        private final List<AtlasQuad> quads;

        public QuadBatchCommand(List<AtlasQuad> quads) {
            this.quads = quads;
        }

        public List<AtlasQuad> quads() {
            return quads;
        }
    }

    public static final class TextBatchCommand implements Command {
        private final List<TextDraw> texts;

        public TextBatchCommand(List<TextDraw> texts) {
            this.texts = texts;
        }

        public List<TextDraw> texts() {
            return texts;
        }
    }

    public static final class AtlasQuad {
        public final float x0, y0, x1, y1;
        public final float u0, v0, u1, v1;
        public final int cTL, cBL, cBR, cTR;

        public AtlasQuad(
                float x0, float y0, float x1, float y1,
                float u0, float v0, float u1, float v1,
                int cTL, int cBL, int cBR, int cTR
        ) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
            this.cTL = cTL;
            this.cBL = cBL;
            this.cBR = cBR;
            this.cTR = cTR;
        }
    }

    public static final class TextDraw {
        public final int x;
        public final int y;
        public final String text;
        public final int argb;
        public final boolean shadow;

        public TextDraw(int x, int y, String text, int argb, boolean shadow) {
            this.x = x;
            this.y = y;
            this.text = text;
            this.argb = argb;
            this.shadow = shadow;
        }
    }

    public static final class RenderStats {
        private final int quadCount;
        private final int textCount;
        private final int quadBatchCount;
        private final int textBatchCount;
        private final int scissorCount;

        public RenderStats(int quadCount, int textCount, int quadBatchCount, int textBatchCount, int scissorCount) {
            this.quadCount = quadCount;
            this.textCount = textCount;
            this.quadBatchCount = quadBatchCount;
            this.textBatchCount = textBatchCount;
            this.scissorCount = scissorCount;
        }

        public int quadCount() {
            return quadCount;
        }

        public int textCount() {
            return textCount;
        }

        public int quadBatchCount() {
            return quadBatchCount;
        }

        public int textBatchCount() {
            return textBatchCount;
        }

        public int scissorCount() {
            return scissorCount;
        }

        @Override
        public String toString() {
            return "RenderStats[quads=" + quadCount
                    + ", quadBatches=" + quadBatchCount
                    + ", texts=" + textCount
                    + ", textBatches=" + textBatchCount
                    + ", scissors=" + scissorCount + "]";
        }
    }

    public static final class CompiledFrame {
        private final List<Command> commands;
        private final RenderStats stats;

        public CompiledFrame(List<Command> commands, RenderStats stats) {
            this.commands = commands;
            this.stats = stats;
        }

        public List<Command> commands() {
            return commands;
        }

        public RenderStats stats() {
            return stats;
        }
    }
}
