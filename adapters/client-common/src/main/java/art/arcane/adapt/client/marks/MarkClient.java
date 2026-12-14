package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.wave.WaveClient;
import art.arcane.adapt.client.world.AreaVolumes;
import net.minecraft.locale.Language;

import java.util.List;

/**
 * Private outlines, lines, ghosts and entity outlines. The fx channel hands {@link FxFrame.Mark} and
 * {@link FxFrame.MarkClear} frames to {@link #accept(FxFrame)}. An entity mark is the vanilla glow outline in the
 * mark's colour, read through {@link #outline(int)}; boxes and ghosts are glowing client block displays
 * ({@link GlowBlocks}); areas are drawn volumes ({@link AreaVolumes}); the world-render hook draws lines and areas.
 */
public final class MarkClient {
    /** What {@link #outline(int)} returns for an entity no mark outlines. */
    public static final int NO_OUTLINE = -1;
    private static final MarkStore STORE = new MarkStore();

    private MarkClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        STORE.clearAll();
    }

    /** Takes a mark frame; false for any other frame. */
    public static boolean accept(FxFrame frame) {
        if (!(frame instanceof FxFrame.Mark) && !(frame instanceof FxFrame.MarkClear)) {
            return false;
        }
        WaveClient.syncLevel();
        if (frame instanceof FxFrame.Mark mark) {
            STORE.apply(localized(mark), System.currentTimeMillis());
            return true;
        }
        if (frame instanceof FxFrame.MarkClear clear) {
            STORE.clear(clear.channel(), clear.key());
            return true;
        }
        return false;
    }

    /** A text mark with its markup resolved in the client's language once, as it arrives. */
    private static FxFrame.Mark localized(FxFrame.Mark mark) {
        if (mark.kind() != FxFrame.Mark.Kind.TEXT || mark.text() == null || mark.text().isEmpty()) {
            return mark;
        }
        Language language = Language.getInstance();
        return new FxFrame.Mark(mark.channel(), mark.key(), mark.kind(), mark.a(), mark.b(), mark.entityId(),
                mark.blockState(), mark.color(), mark.alpha(), mark.width(), mark.filled(), mark.throughWalls(),
                mark.durationTicks(), MarkText.local(mark.text(), language::getOrDefault), mark.value());
    }

    public static List<ClientMark> visible() {
        return STORE.visible(System.currentTimeMillis());
    }

    /** The RGB outline colour of the entity with this network id, or {@link #NO_OUTLINE}. */
    public static int outline(int entityId) {
        int glow = GlowBlocks.outline(entityId);
        return glow != NO_OUTLINE ? glow : STORE.outline(entityId, System.currentTimeMillis(), NO_OUTLINE);
    }

    /** Keeps the glow blocks and drawn areas in step with the visible marks, once a client tick. */
    public static void tick() {
        List<ClientMark> visible = visible();
        GlowBlocks.tick(visible);
        AreaVolumes.tick(visible);
    }

    /** Drops every mark, as when the client leaves a server or changes world. */
    public static void reset() {
        STORE.clearAll();
        GlowBlocks.reset();
        AreaVolumes.reset();
    }
}
