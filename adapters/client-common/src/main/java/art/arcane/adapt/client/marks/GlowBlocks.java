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
 */
public final class GlowBlocks {
    private static final int FULL_BRIGHT = (15 << 4) | (15 << 20);
    private static final float INFLATE = 0.01F;
    private static final int FIRST_ID = -0x2F000000;
    private static final Map<String, Shown> SHOWN = new HashMap<>();
    private static final Map<Integer, Integer> OUTLINES = new HashMap<>();
    private static ClientLevel level;
    private static int nextId = FIRST_ID;

    private GlowBlocks() {
    }

    /** What one mark asks to be drawn: the box, its colour and the block state text, if any. */
    record Spec(double x, double y, double z, double sizeX, double sizeY, double sizeZ, int color, String state) {
    }

    private record Shown(Spec spec, int entityId) {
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

    /** The RGB glow of a client glow block with this entity id, or {@link MarkClient#NO_OUTLINE}. */
    static int outline(int entityId) {
        Integer color = OUTLINES.get(entityId);
        return color == null ? MarkClient.NO_OUTLINE : color;
    }

    /** Matches the shown glow blocks to the marks now visible, once a client tick. */
    static void tick(List<ClientMark> marks) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            SHOWN.clear();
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
            String key = mark.frame().channel() + '\u0000' + mark.frame().key();
            wanted.add(key);
            Shown shown = SHOWN.get(key);
            if (shown != null && shown.spec().equals(spec) && current.getEntity(shown.entityId()) != null) {
                continue;
            }
            if (shown != null) {
                remove(current, shown);
            }
            int id = spawn(current, spec);
            SHOWN.put(key, new Shown(spec, id));
            if (spec.color() != MarkClient.NO_OUTLINE) {
                OUTLINES.put(id, spec.color());
            }
        }
        Iterator<Map.Entry<String, Shown>> iterator = SHOWN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Shown> entry = iterator.next();
            if (!wanted.contains(entry.getKey())) {
                remove(current, entry.getValue());
                iterator.remove();
            }
        }
    }

    /** Drops every glow block, as when the client leaves a server or changes world. */
    static void reset() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != null && current == level) {
            for (Shown shown : SHOWN.values()) {
                remove(current, shown);
            }
        }
        SHOWN.clear();
        OUTLINES.clear();
    }

    private static void remove(ClientLevel current, Shown shown) {
        OUTLINES.remove(shown.entityId());
        if (current.getEntity(shown.entityId()) != null) {
            current.removeEntity(shown.entityId(), Entity.RemovalReason.DISCARDED);
        }
    }

    private static int spawn(ClientLevel current, Spec spec) {
        Display.BlockDisplay display = new Display.BlockDisplay(FeatureEntityTypes.blockDisplay(), current);
        int id = nextId--;
        if (nextId > FIRST_ID || nextId < FIRST_ID - 0x00FFFFFF) {
            nextId = FIRST_ID;
        }
        display.setId(id);
        display.setPos(spec.x(), spec.y(), spec.z());
        SynchedEntityData data = display.getEntityData();
        data.set(BlockDisplayDataAccess.adapt$blockState(), block(current, spec));
        data.set(DisplayDataAccess.adapt$translation(), new Vector3f(-INFLATE, -INFLATE, -INFLATE));
        data.set(DisplayDataAccess.adapt$scale(), new Vector3f((float) spec.sizeX() + 2.0F * INFLATE,
                (float) spec.sizeY() + 2.0F * INFLATE, (float) spec.sizeZ() + 2.0F * INFLATE));
        data.set(DisplayDataAccess.adapt$brightness(), FULL_BRIGHT);
        if (spec.color() != MarkClient.NO_OUTLINE) {
            data.set(DisplayDataAccess.adapt$glowColor(), spec.color());
        }
        LevelEntities.add(current, display);
        return id;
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
