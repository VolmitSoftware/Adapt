package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The texture a block shows in a chip, mound or floor surface: the block's own {@code textures/block/<name>.png} in
 * its own namespace, or the face that reads as the block when its plain name has no texture, and stone only when the
 * block has no texture at all.
 */
final class BlockTextures {
    private static final Id STONE = Id.minecraft("textures/block/stone.png");
    // Blocks whose own texture is the wrong read for broken pieces of them: grass breaks as dirt, the floor-only blocks show their top.
    private static final Map<String, String> FACES = Map.of(
            "grass_block", "dirt",
            "snow_block", "snow",
            "magma_block", "magma",
            "podzol", "podzol_top",
            "mycelium", "mycelium_top",
            "dirt_path", "dirt_path_top",
            "smooth_quartz", "quartz_block_bottom",
            "smooth_sandstone", "sandstone_top",
            "smooth_red_sandstone", "red_sandstone_top");
    private static final List<String> SHAPES = List.of("_fence_gate", "_pressure_plate", "_stairs", "_slab", "_wall",
            "_fence", "_button");
    private static final Map<Id, Id> RESOLVED = new ConcurrentHashMap<>();
    private static volatile Predicate<Id> present = (Id texture) -> true;

    private BlockTextures() {
    }

    /** Uses {@code lookup} to tell whether a texture exists, forgetting what was resolved before. */
    static void use(Predicate<Id> lookup) {
        present = lookup;
        RESOLVED.clear();
    }

    /** The texture for {@code block}, resolved once per block. */
    static Id of(Id block) {
        if (block == null) {
            return STONE;
        }
        return RESOLVED.computeIfAbsent(block, (Id key) -> resolve(key, present));
    }

    /** The texture for {@code block} among the textures {@code present} accepts. */
    static Id resolve(Id block, Predicate<Id> present) {
        if (block == null) {
            return STONE;
        }
        String name = block.path().startsWith("waxed_") ? block.path().substring("waxed_".length()) : block.path();
        Id found = named(block.namespace(), name, present);
        if (found == null) {
            for (String shape : SHAPES) {
                if (name.endsWith(shape)) {
                    String base = name.substring(0, name.length() - shape.length());
                    found = first(block.namespace(), present, base, base + "s", base + "_planks");
                    break;
                }
            }
        }
        return found == null ? STONE : found;
    }

    private static Id first(String namespace, Predicate<Id> present, String... names) {
        for (String name : names) {
            Id found = named(namespace, name, present);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Id named(String namespace, String name, Predicate<Id> present) {
        String face = FACES.get(name);
        if (face != null) {
            return texture(namespace, face, present);
        }
        if (name.endsWith("_wood")) {
            return texture(namespace, name.substring(0, name.length() - "_wood".length()) + "_log", present);
        }
        if (name.endsWith("_hyphae")) {
            return texture(namespace, name.substring(0, name.length() - "_hyphae".length()) + "_stem", present);
        }
        for (String candidate : new String[]{name, name + "_side", name + "_top", name + "_0"}) {
            Id found = texture(namespace, candidate, present);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Id texture(String namespace, String name, Predicate<Id> present) {
        Id texture = Id.of(namespace, "textures/block/" + name + ".png");
        return present.test(texture) ? texture : null;
    }
}
