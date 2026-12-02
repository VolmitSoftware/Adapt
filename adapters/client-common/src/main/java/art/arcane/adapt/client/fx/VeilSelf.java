package art.arcane.adapt.client.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * A veiled player still sees their own body in third person: faded as vanilla draws an invisible teammate, and
 * outlined so it stays readable against the world.
 */
public final class VeilSelf {
    private VeilSelf() {
    }

    /** Whether {@code entity} is this client's own veiled player. */
    public static boolean shows(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        return entity != null && entity == minecraft.player && entity.level().isClientSide() && ClientFx.veiled();
    }
}
