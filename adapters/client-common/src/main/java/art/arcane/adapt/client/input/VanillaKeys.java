package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.VanillaAction;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

/** The vanilla mappings a binding can follow. */
final class VanillaKeys {
    private VanillaKeys() {
    }

    static String defaultName(VanillaAction action) {
        return switch (action) {
            case JUMP -> "key.keyboard.space";
            case SNEAK -> "key.keyboard.left.shift";
            case SPRINT -> "key.keyboard.left.control";
            case ATTACK -> "key.mouse.left";
            case USE -> "key.mouse.right";
            case SWAP_HANDS -> "key.keyboard.f";
            case DROP -> "key.keyboard.q";
            case PICK -> "key.mouse.middle";
        };
    }

    static KeyMapping mapping(Options options, VanillaAction action) {
        return switch (action) {
            case JUMP -> options.keyJump;
            case SNEAK -> options.keyShift;
            case SPRINT -> options.keySprint;
            case ATTACK -> options.keyAttack;
            case USE -> options.keyUse;
            case SWAP_HANDS -> options.keySwapOffhand;
            case DROP -> options.keyDrop;
            case PICK -> options.keyPickItem;
        };
    }

    static boolean shift(InputConstants.Key key) {
        return key.getType() != InputConstants.Type.MOUSE
            && (key.getValue() == InputConstants.KEY_LSHIFT || key.getValue() == InputConstants.KEY_RSHIFT);
    }
}
