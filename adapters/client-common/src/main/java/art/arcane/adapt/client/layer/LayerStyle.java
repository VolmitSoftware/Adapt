package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What one layer puts on screen, read from the look the server declared for it. A shell coats the entity's own model
 * in a block texture, or in a skin-layout texture chosen by the body's main arm; a decal is an inset card flush on a body face; a carried item sits at an anchor; a count adds
 * pips to the entity's one pip row. A layer with no look draws nothing.
 */
public record LayerStyle(Shell shell, String texture, int color, LayerLook.Anchor anchor, Id item, String decal,
                         boolean counted) {
    public enum Shell {
        NONE, TEXTURE, SIDED
    }

    /** One colour's share of the single pip row over an entity's head. */
    public record PipRun(int color, int count) {
    }

    static final int MAX_PIPS = 10;
    static final LayerStyle NOTHING = new LayerStyle(Shell.NONE, "", 0xFFFFFFFF, LayerLook.Anchor.BODY, null, null,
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
            case ITEM -> new LayerStyle(Shell.NONE, "", color, look.anchor(),
                    layer.item() != null ? layer.item() : look.block(), null, counted);
            case TINT -> look.block() == null ? NOTHING
                    : new LayerStyle(Shell.TEXTURE, texture(look.block()), color, look.anchor(), null, null, counted);
            case PIPS -> new LayerStyle(Shell.NONE, "", color, look.anchor(), null, null, true);
            case COAT -> layer.item() == null ? NOTHING
                    : new LayerStyle(Shell.TEXTURE, coatTexture(layer.item()), color, look.anchor(), null, null, false);
            case INSET -> look.block() == null ? NOTHING
                    : new LayerStyle(Shell.NONE, "", color, look.anchor(), null,
                    look.block().namespace() + ":textures/" + look.block().path() + ".png", counted);
            case SKIN -> look.block() == null ? NOTHING
                    : new LayerStyle(Shell.SIDED, look.block().namespace() + ":textures/" + look.block().path(), color,
                    look.anchor(), null, null, false);
        };
    }

    /** One skin layer redrawn on a first-person arm: its texture for that arm and its colour. */
    public record ArmSkin(String texture, int color) {
    }

    /**
     * What the local player's first-person arm draws over itself: every skin layer in its texture for the right arm
     * when {@code rightArm}, else the left. Other layers stay off the first-person arm.
     */
    public static List<ArmSkin> armSkins(List<ClientLayer> layers, boolean rightArm) {
        List<ArmSkin> skins = new ArrayList<>();
        for (ClientLayer layer : layers) {
            LayerStyle style = of(layer);
            if (style.shell() == Shell.SIDED) {
                skins.add(new ArmSkin(style.texture(!rightArm), style.color()));
            }
        }
        return List.copyOf(skins);
    }

    /** The shell texture for a body whose main arm is the left one when {@code leftHanded}. */
    public String texture(boolean leftHanded) {
        return shell == Shell.SIDED ? texture + (leftHanded ? "_left.png" : "_right.png") : texture;
    }

    /**
     * The one pip row an entity draws: each counted layer's pips in its own colour, oldest layer first, ten at most in
     * all, so stacked states never pile up rows.
     */
    public static List<PipRun> pipRow(List<ClientLayer> layers) {
        List<PipRun> row = new ArrayList<>();
        int left = MAX_PIPS;
        for (ClientLayer layer : layers) {
            if (left <= 0) {
                break;
            }
            LayerStyle style = of(layer);
            int count = Math.min(left, style.pipCount(layer.value()));
            if (count > 0) {
                row.add(new PipRun(0xFF000000 | style.color(), count));
                left -= count;
            }
        }
        return List.copyOf(row);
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
