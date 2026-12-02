package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.KeyModifier;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/** The loader's key mapping of one declared binding. */
public interface BoundKey {
    KeyMapping mapping();

    InputConstants.Key key();

    KeyModifier modifier();

    /** Sets key and modifier; the caller rebuilds the key table and saves the options. */
    void bind(InputConstants.Key key, KeyModifier modifier);

    /** True where the loader has no native modifiers and Adapt keeps the modifier in its own config. */
    boolean keepsModifier();
}
