package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * What one layer puts on screen, read from the look the server declared for it. A shell coats the entity's own model
 * in a block texture or the charged-creeper swirl; a decal is a small break-stage mark at one anchor; a carried item
 * sits at an anchor; a count is drawn as pips over the head. A layer with no look draws nothing.
 */
public record LayerStyle(Shell shell, String texture, int color, LayerLook.Anchor anchor, boolean carries,
                         String decal, boolean counted) {
    public enum Shell {
        NONE, TEXTURE, SWIRL
    }

    static final int MAX_PIPS = 10;
    static final LayerStyle NOTHING = new LayerStyle(Shell.NONE, "", 0xFFFFFFFF, LayerLook.Anchor.BODY, false, null,
            false);

    private static final Map<String, String> COAT_TEXTURES = Map.of("grass_block", "dirt", "podzol", "podzol_top",
            "mycelium", "mycelium_top", "dirt_path", "dirt_path_top", "muddy_mangrove_roots", "muddy_mangrove_roots_top",
            "snow_block", "snow", "farmland", "farmland");

    public static LayerStyle of(ClientLayer layer) {
        LayerLook look = layer.look() == null ? LayerLook.NONE : layer.look();
        int color = withTint(look.color(), layer.color());
        boolean counted = look.counted();
        return switch (look.kind()) {
            case NONE -> NOTHING;
            case ITEM -> new LayerStyle(Shell.NONE, "", color, look.anchor(), layer.item() != null, null, counted);
            case TINT -> look.block() == null ? NOTHING
                    : new LayerStyle(Shell.TEXTURE, texture(look.block()), color, look.anchor(), false, null, counted);
            case PIPS -> new LayerStyle(Shell.NONE, "", color, look.anchor(), false, null, true);
            case AURA -> new LayerStyle(Shell.SWIRL, "", color, look.anchor(), false, null, counted);
            case CRACK -> new LayerStyle(Shell.NONE, "", color, look.anchor(), false, "minecraft:textures/block/destroy_stage_"
                    + (layer.value() > 0 ? Math.min(9, layer.value()) : 5) + ".png", false);
            case COAT -> layer.item() == null ? NOTHING
                    : new LayerStyle(Shell.TEXTURE, coatTexture(layer.item()), color, look.anchor(), false, null, false);
        };
    }

    public int pipCount(int value) {
        return counted ? Math.max(0, Math.min(MAX_PIPS, value)) : 0;
    }

    static String texture(Id block) {
        return block.namespace() + ":textures/block/" + block.path() + ".png";
    }

    static String coatTexture(Id block) {
        return block.namespace() + ":textures/block/" + COAT_TEXTURES.getOrDefault(block.path(), block.path()) + ".png";
    }

    private static int withTint(int base, int tint) {
        if (tint < 0) {
            return base;
        }
        return (base & 0xFF000000) | (tint & 0xFFFFFF);
    }
}
