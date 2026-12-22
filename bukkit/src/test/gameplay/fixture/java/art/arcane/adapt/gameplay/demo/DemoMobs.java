package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.PaperFallback;
import org.bukkit.Material;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;

/** Preparation shared by the studio's mobs: sparring partners and walk-ins. */
final class DemoMobs {
    private static final boolean BURN_TOGGLE = PaperFallback.hasMethod(Zombie.class, "setShouldBurnInDay", boolean.class);

    private DemoMobs() {
    }

    /** Sparring mobs keep their AI unless the set asks for a still target. */
    static void prepareSparring(Entity entity, boolean still) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        living.setRemoveWhenFarAway(false);
        if (still) {
            living.setAI(false);
        }
        if (living instanceof Zombie) {
            Objects.requireNonNull(living.getEquipment()).setHelmet(new ItemStack(Material.LEATHER_HELMET));
        }
        if (living instanceof AbstractSkeleton) {
            Objects.requireNonNull(living.getEquipment()).setItemInMainHand(new ItemStack(Material.BOW));
        }
        keepOutOfSun(living);
    }

    /** Keeps a noon take's zombies and skeletons from burning; Spigot cannot stop the burn, so a helmet covers them there. */
    static void keepOutOfSun(LivingEntity living) {
        if (BURN_TOGGLE) {
            if (living instanceof Zombie zombie) {
                zombie.setShouldBurnInDay(false);
            } else if (living instanceof AbstractSkeleton skeleton) {
                skeleton.setShouldBurnInDay(false);
            }
            return;
        }
        EntityEquipment equipment = living.getEquipment();
        if ((living instanceof Zombie || living instanceof AbstractSkeleton) && equipment != null
                && (equipment.getHelmet() == null || equipment.getHelmet().getType().isAir())) {
            equipment.setHelmet(new ItemStack(Material.LEATHER_HELMET));
        }
    }
}
