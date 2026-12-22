package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

import java.util.ArrayList;
import java.util.List;

/** Firework rockets through the fireworks item component and a crossbow-style rocket entity. */
public final class ModFireworkPort implements FireworkPort {
    private static final Rgb WHITE = new Rgb(255, 255, 255);

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public ItemRef rocket(int flight, List<Burst> bursts) {
        List<FireworkExplosion> explosions = new ArrayList<>();
        for (Burst burst : bursts == null ? List.<Burst>of() : bursts) {
            if (burst != null) {
                explosions.add(new FireworkExplosion(FireworkExplosion.Shape.valueOf(burst.shape().name()),
                    colors(burst.colors().isEmpty() ? List.of(WHITE) : burst.colors()), colors(burst.fades()), burst.trail(),
                    burst.twinkle()));
            }
        }
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.set(DataComponents.FIREWORKS, new Fireworks(Math.max(0, Math.min(3, flight)), explosions));
        return ModRefs.item(stack);
    }

    @Override
    public ProjectileRef launch(Loc at, Vec3 velocity, ItemRef rocket, EntityRef shooter) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        ItemStack stack = rocket == null ? ItemStack.EMPTY : ModRefs.item(rocket);
        if (level == null || !stack.is(Items.FIREWORK_ROCKET) || velocity == null || !velocity.isFinite()) {
            return null;
        }
        Entity owner = shooter == null ? null : ModRefs.entity(shooter);
        FireworkRocketEntity firework = new FireworkRocketEntity(level, stack.copy(), owner, at.x(), at.y(), at.z(), true);
        firework.setDeltaMovement(ModConversions.vec(velocity));
        return level.addFreshEntity(firework) && ModRefs.entity(firework) instanceof ProjectileRef ref ? ref : null;
    }

    private static IntList colors(List<Rgb> colors) {
        IntList out = new IntArrayList(colors.size());
        for (Rgb color : colors) {
            out.add(color.packed());
        }
        return out;
    }
}
