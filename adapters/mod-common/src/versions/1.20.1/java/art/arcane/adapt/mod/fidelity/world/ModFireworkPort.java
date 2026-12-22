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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.FireworkRocketItem;

import java.util.List;

/** Firework rockets through the rocket item tag, as vanilla keeps it on this version, and a crossbow-style rocket entity. */
public final class ModFireworkPort implements FireworkPort {
    private static final Rgb WHITE = new Rgb(255, 255, 255);

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public ItemRef rocket(int flight, List<Burst> bursts) {
        ListTag explosions = new ListTag();
        for (Burst burst : bursts == null ? List.<Burst>of() : bursts) {
            if (burst != null) {
                CompoundTag explosion = new CompoundTag();
                explosion.putByte(FireworkRocketItem.TAG_EXPLOSION_TYPE,
                    (byte) FireworkRocketItem.Shape.valueOf(burst.shape().name()).getId());
                explosion.putIntArray(FireworkRocketItem.TAG_EXPLOSION_COLORS,
                    colors(burst.colors().isEmpty() ? List.of(WHITE) : burst.colors()));
                explosion.putIntArray(FireworkRocketItem.TAG_EXPLOSION_FADECOLORS, colors(burst.fades()));
                explosion.putBoolean(FireworkRocketItem.TAG_EXPLOSION_TRAIL, burst.trail());
                explosion.putBoolean(FireworkRocketItem.TAG_EXPLOSION_FLICKER, burst.twinkle());
                explosions.add(explosion);
            }
        }
        CompoundTag fireworks = new CompoundTag();
        fireworks.putByte(FireworkRocketItem.TAG_FLIGHT, (byte) Math.max(0, Math.min(3, flight)));
        fireworks.put(FireworkRocketItem.TAG_EXPLOSIONS, explosions);
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.getOrCreateTag().put(FireworkRocketItem.TAG_FIREWORKS, fireworks);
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

    private static int[] colors(List<Rgb> colors) {
        int[] out = new int[colors.size()];
        for (int index = 0; index < out.length; index++) {
            out[index] = colors.get(index).packed();
        }
        return out;
    }
}
