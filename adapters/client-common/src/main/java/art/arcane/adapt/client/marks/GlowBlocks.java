package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.feature.FeatureEntityTypes;
import art.arcane.adapt.mod.feature.mixin.BlockDisplayDataAccess;
import art.arcane.adapt.mod.feature.mixin.DisplayDataAccess;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * BOX and GHOST marks as client-only block displays wearing the vanilla glow outline in the mark's colour, so a marked
 * block reads as the block itself glowing through walls. A cell that holds a block shows that block; any other box is a
 * pane of glass stretched over it. A box that names a block state is a solid copy of that block with no outline.
 *
 * <p>An outlined block grows out of its centre as its glow comes up, holds, and shrinks back as the glow dims when its
 * mark ends. One standing in for a block of the world leaves the same way while that block is gone and comes back with
 * it. A mark that moves or changes under the same key swaps at once, with no shrink or regrow.
 */
public final class GlowBlocks {
    private static final int FULL_BRIGHT = (15 << 4) | (15 << 20);
    private static final float INFLATE = 0.01F;
    private static final int FIRST_ID = -0x2F000000;
    static final int EASE_IN_TICKS = 6;
    static final int EASE_OUT_TICKS = 10;
    private static final long MILLIS_PER_TICK = 50L;
    private static final float DIMMEST = 0.25F;
    private static final float SEED = 0.001F;
    private static final int KEPT_MISSING_TICKS = 1;
    private static final Map<String, Shown> SHOWN = new HashMap<>();
    private static final List<Shown> LEAVING = new ArrayList<>();
    private static final Map<Integer, Shown> OUTLINES = new HashMap<>();
    private static ClientLevel level;
    private static int nextId = FIRST_ID;

    private GlowBlocks() {
    }

    /** What one mark asks to be drawn: the box, its colour and the block state text, if any. */
    record Spec(double x, double y, double z, double sizeX, double sizeY, double sizeZ, int color, String state) {
    }

    /** One glow block: its entity, whether it copies a block of the world, and where it is in its life. */
    private static final class Shown {
        private final Spec spec;
        private final Display.BlockDisplay display;
        private final boolean worldBlock;
        private long shownAt = System.currentTimeMillis();
        private long leftAt;
        private int age;
        private int leaving = -1;
        private int missing;
        private boolean gone;

        private Shown(Spec spec, Display.BlockDisplay display, boolean worldBlock) {
            this.spec = spec;
            this.display = display;
            this.worldBlock = worldBlock;
        }

        private boolean outlined() {
            return spec.color() != MarkClient.NO_OUTLINE;
        }
    }

    /** The glow block one BOX or GHOST mark asks for; null for every other kind or a box with no volume. */
    static Spec spec(FxFrame.Mark frame) {
        if (frame.kind() == FxFrame.Mark.Kind.GHOST) {
            return new Spec(Math.floor(frame.a().x()), Math.floor(frame.a().y()), Math.floor(frame.a().z()), 1.0D, 1.0D, 1.0D,
                    rgb(frame.color()), frame.blockState() == null ? "" : frame.blockState());
        }
        if (frame.kind() != FxFrame.Mark.Kind.BOX || frame.b() == null || frame.b().x() <= 0.0D || frame.b().y() <= 0.0D
                || frame.b().z() <= 0.0D) {
            return null;
        }
        String state = frame.blockState() == null ? "" : frame.blockState();
        return new Spec(frame.a().x(), frame.a().y(), frame.a().z(), frame.b().x(), frame.b().y(), frame.b().z(),
                state.isEmpty() ? rgb(frame.color()) : MarkClient.NO_OUTLINE, state);
    }

    /** Whether a spec covers exactly one block cell, so the block there can stand in for it. */
    static boolean unitCell(Spec spec) {
        return spec.sizeX() == 1.0D && spec.sizeY() == 1.0D && spec.sizeZ() == 1.0D && spec.x() == Math.floor(spec.x())
                && spec.y() == Math.floor(spec.y()) && spec.z() == Math.floor(spec.z());
    }

    /** {@code ns:path[name=value,...]} as its id and its property pairs. */
    static String[] parts(String state) {
        int open = state.indexOf('[');
        if (open < 0 || !state.endsWith("]")) {
            return new String[]{state};
        }
        String properties = state.substring(open + 1, state.length() - 1);
        String[] pairs = properties.isEmpty() ? new String[0] : properties.split(",");
        String[] parts = new String[pairs.length + 1];
        parts[0] = state.substring(0, open);
        System.arraycopy(pairs, 0, parts, 1, pairs.length);
        return parts;
    }

    private static int rgb(int color) {
        return color == FxFrame.NO_COLOR ? 0xFFFFFF : color & 0xFFFFFF;
    }

    /** The RGB glow of a client glow block with this entity id right now, or {@link MarkClient#NO_OUTLINE}. */
    static int outline(int entityId) {
        Shown shown = OUTLINES.get(entityId);
        if (shown == null) {
            return MarkClient.NO_OUTLINE;
        }
        long now = System.currentTimeMillis();
        return glow(shown.spec.color(), strength(now - shown.shownAt, shown.leftAt == 0L ? -1L : now - shown.leftAt));
    }

    /**
     * How far up a glow is, 0 to 1: eased in over {@link #EASE_IN_TICKS} from when it was shown and out over
     * {@link #EASE_OUT_TICKS} from when it left; {@code sinceLeft} is negative while it holds.
     */
    static float strength(long sinceShown, long sinceLeft) {
        float in = Math.max(0.0F, Math.min(1.0F, sinceShown / (float) (EASE_IN_TICKS * MILLIS_PER_TICK)));
        float out = sinceLeft < 0L ? 1.0F
                : 1.0F - Math.max(0.0F, Math.min(1.0F, sinceLeft / (float) (EASE_OUT_TICKS * MILLIS_PER_TICK)));
        float linear = Math.min(in, out);
        return linear * linear * (3.0F - 2.0F * linear);
    }

    /** {@code color} dimmed toward a quarter of itself as {@code strength} falls to 0. */
    static int glow(int color, float strength) {
        float share = DIMMEST + (1.0F - DIMMEST) * Math.max(0.0F, Math.min(1.0F, strength));
        int red = Math.round(((color >> 16) & 0xFF) * share);
        int green = Math.round(((color >> 8) & 0xFF) * share);
        int blue = Math.round((color & 0xFF) * share);
        return (red << 16) | (green << 8) | blue;
    }

    /** Matches the shown glow blocks to the marks now visible, once a client tick. */
    static void tick(List<ClientMark> marks) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            SHOWN.clear();
            LEAVING.clear();
            OUTLINES.clear();
            level = current;
        }
        if (current == null) {
            return;
        }
        Set<String> wanted = new HashSet<>();
        for (ClientMark mark : marks) {
            Spec spec = spec(mark.frame());
            if (spec == null) {
                continue;
            }
            String key = mark.frame().channel() + '|' + mark.frame().key();
            wanted.add(key);
            Shown shown = SHOWN.get(key);
            if (shown == null) {
                SHOWN.put(key, spawn(current, spec, null));
                continue;
            }
            shown.missing = 0;
            if (!shown.spec.equals(spec)) {
                remove(current, shown);
                SHOWN.put(key, spawn(current, spec, shown));
            } else if (shown.gone ? shown.worldBlock && cell(current, spec) == Cell.BLOCK
                    : current.getEntity(shown.display.getId()) == null) {
                remove(current, shown);
                SHOWN.put(key, spawn(current, spec, null));
            }
        }
        Iterator<Map.Entry<String, Shown>> iterator = SHOWN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Shown> entry = iterator.next();
            Shown shown = entry.getValue();
            if (wanted.contains(entry.getKey())) {
                advance(current, shown);
                continue;
            }
            if (shown.outlined() && !shown.gone && shown.missing++ < KEPT_MISSING_TICKS) {
                advance(current, shown);
                continue;
            }
            iterator.remove();
            if (shown.gone) {
                continue;
            }
            if (shown.outlined()) {
                leave(shown);
                LEAVING.add(shown);
            } else {
                remove(current, shown);
            }
        }
        LEAVING.removeIf((Shown shown) -> {
            advance(current, shown);
            return shown.gone;
        });
    }

    private enum Cell {
        UNKNOWN, EMPTY, BLOCK
    }

    /** What the cell a spec starts in holds; unknown while its chunk is not on this client. */
    private static Cell cell(ClientLevel current, Spec spec) {
        BlockPos at = BlockPos.containing(spec.x(), spec.y(), spec.z());
        if (!current.hasChunk(at.getX() >> 4, at.getZ() >> 4)) {
            return Cell.UNKNOWN;
        }
        return current.getBlockState(at).isAir() ? Cell.EMPTY : Cell.BLOCK;
    }

    /** One tick of a glow block's life: it grows in, leaves once the block it copies is gone, and ends after shrinking. */
    private static void advance(ClientLevel current, Shown shown) {
        if (shown.gone || !shown.outlined()) {
            return;
        }
        shown.age++;
        if (shown.age == 2) {
            resize(shown, 1.0F, EASE_IN_TICKS);
        }
        if (shown.leaving < 0 && shown.worldBlock && shown.age > 2 && cell(current, shown.spec) == Cell.EMPTY) {
            leave(shown);
        }
        if (shown.leaving >= 0 && ++shown.leaving > EASE_OUT_TICKS) {
            remove(current, shown);
        }
    }

    private static void leave(Shown shown) {
        if (shown.leaving >= 0) {
            return;
        }
        shown.leaving = 0;
        shown.leftAt = System.currentTimeMillis();
        resize(shown, SEED, EASE_OUT_TICKS);
    }

    /** Moves the block toward {@code share} of its size about its centre over {@code ticks}. */
    private static void resize(Shown shown, float share, int ticks) {
        Spec spec = shown.spec;
        float x = (float) spec.sizeX() + 2.0F * INFLATE;
        float y = (float) spec.sizeY() + 2.0F * INFLATE;
        float z = (float) spec.sizeZ() + 2.0F * INFLATE;
        SynchedEntityData data = shown.display.getEntityData();
        data.set(DisplayDataAccess.adapt$translation(), new Vector3f(x * (1.0F - share) * 0.5F - INFLATE,
                y * (1.0F - share) * 0.5F - INFLATE, z * (1.0F - share) * 0.5F - INFLATE));
        data.set(DisplayDataAccess.adapt$scale(), new Vector3f(x * share, y * share, z * share));
        data.set(DisplayDataAccess.adapt$interpolationDuration(), ticks);
        data.set(DisplayDataAccess.adapt$interpolationDelay(), 0, true);
    }

    /** Drops every glow block, as when the client leaves a server or changes world. */
    static void reset() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != null && current == level) {
            for (Shown shown : SHOWN.values()) {
                remove(current, shown);
            }
            for (Shown shown : LEAVING) {
                remove(current, shown);
            }
        }
        SHOWN.clear();
        LEAVING.clear();
        OUTLINES.clear();
    }

    private static void remove(ClientLevel current, Shown shown) {
        shown.gone = true;
        int id = shown.display.getId();
        OUTLINES.remove(id);
        if (current.getEntity(id) != null) {
            current.removeEntity(id, Entity.RemovalReason.DISCARDED);
        }
    }

    /**
     * Adds the glow block for {@code spec}. With no {@code replaced} an outlined one starts as a seed and grows in; one
     * that takes over a live key from {@code replaced} stands at full size at once and keeps that block's glow.
     */
    private static Shown spawn(ClientLevel current, Spec spec, Shown replaced) {
        Display.BlockDisplay display = new Display.BlockDisplay(FeatureEntityTypes.blockDisplay(), current);
        int id = nextId--;
        if (nextId > FIRST_ID || nextId < FIRST_ID - 0x00FFFFFF) {
            nextId = FIRST_ID;
        }
        display.setId(id);
        display.setPos(spec.x(), spec.y(), spec.z());
        BlockState state = block(current, spec);
        Shown shown = new Shown(spec, display, spec.state().isEmpty() && unitCell(spec)
                && cell(current, spec) == Cell.BLOCK);
        SynchedEntityData data = display.getEntityData();
        data.set(BlockDisplayDataAccess.adapt$blockState(), state);
        data.set(DisplayDataAccess.adapt$brightness(), FULL_BRIGHT);
        if (shown.outlined()) {
            data.set(DisplayDataAccess.adapt$glowColor(), spec.color());
            if (replaced != null && replaced.outlined() && replaced.leaving < 0) {
                shown.shownAt = replaced.shownAt;
                shown.age = Math.max(2, replaced.age);
                resize(shown, 1.0F, 0);
            } else {
                resize(shown, SEED, 0);
            }
            OUTLINES.put(id, shown);
        } else {
            resize(shown, 1.0F, 0);
        }
        LevelEntities.add(current, display);
        return shown;
    }

    private static BlockState block(ClientLevel current, Spec spec) {
        if (!spec.state().isEmpty()) {
            BlockState parsed = parse(spec.state());
            if (parsed != null) {
                return parsed;
            }
        }
        if (unitCell(spec)) {
            BlockState there = current.getBlockState(BlockPos.containing(spec.x(), spec.y(), spec.z()));
            if (!there.isAir()) {
                return there;
            }
        }
        return Blocks.GLASS.defaultBlockState();
    }

    private static BlockState parse(String text) {
        String[] parts = parts(text);
        int colon = parts[0].indexOf(':');
        Id id = colon < 0 ? Id.minecraft(parts[0]) : Id.of(parts[0].substring(0, colon), parts[0].substring(colon + 1));
        Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(ModConversions.identifier(id));
        if (found.isEmpty() || found.get().defaultBlockState().isAir()) {
            return null;
        }
        BlockState state = found.get().defaultBlockState();
        for (int index = 1; index < parts.length; index++) {
            int equals = parts[index].indexOf('=');
            if (equals > 0) {
                Property<?> property = state.getBlock().getStateDefinition().getProperty(parts[index].substring(0, equals));
                if (property != null) {
                    state = with(state, property, parts[index].substring(equals + 1));
                }
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        Optional<T> parsed = property.getValue(value);
        return parsed.isPresent() ? state.setValue(property, parsed.get()) : state;
    }
}
