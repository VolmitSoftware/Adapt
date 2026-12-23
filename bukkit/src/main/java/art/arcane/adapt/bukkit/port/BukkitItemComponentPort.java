package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.util.common.compat.PaperApi;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Crossbow loads through {@link CrossbowMeta} (Spigot and Paper); blocks_attacks through Paper's data components. */
public final class BukkitItemComponentPort implements ItemComponentPort {
  private static volatile boolean blocksAttacksSupported = PaperApi.isPaper();

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean blocksAttacks(ItemRef item, BlocksAttacksSpec spec) {
    if (item == null || item.isEmpty() || !blocksAttacksSupported) {
      return false;
    }
    ItemStack stack = BukkitRefs.item(item);
    try {
      if (spec == null) {
        Paper.clear(stack);
      } else {
        Paper.stamp(stack, spec);
      }
      return true;
    } catch (NoClassDefFoundError | NoSuchMethodError | NoSuchFieldError absent) {
      blocksAttacksSupported = false;
      return false;
    }
  }

  @Override
  public List<ItemRef> chargedProjectiles(ItemRef crossbow) {
    if (crossbow == null || !(BukkitRefs.item(crossbow).getItemMeta() instanceof CrossbowMeta meta)) {
      return List.of();
    }
    List<ItemRef> out = new ArrayList<>();
    for (ItemStack projectile : meta.getChargedProjectiles()) {
      out.add(BukkitRefs.item(projectile.clone()));
    }
    return out;
  }

  @Override
  public boolean setChargedProjectiles(ItemRef crossbow, List<ItemRef> projectiles) {
    ItemStack stack = crossbow == null ? null : BukkitRefs.item(crossbow);
    ItemMeta meta = stack == null ? null : stack.getItemMeta();
    if (!(meta instanceof CrossbowMeta crossbowMeta) || projectiles == null) {
      return false;
    }
    List<ItemStack> load = new ArrayList<>();
    for (ItemRef projectile : projectiles) {
      if (projectile != null && !projectile.isEmpty()) {
        load.add(BukkitRefs.item(projectile).clone());
      }
    }
    crossbowMeta.setChargedProjectiles(load);
    stack.setItemMeta(crossbowMeta);
    return true;
  }

  /** Loaded only when a blocks_attacks write is asked for, so servers without the component never resolve it. */
  private static final class Paper {
    private Paper() {
    }

    static void stamp(ItemStack stack, BlocksAttacksSpec spec) {
      stack.setData(DataComponentTypes.BLOCKS_ATTACKS, BlocksAttacks.blocksAttacks()
          .blockDelaySeconds(spec.blockDelaySeconds())
          .disableCooldownScale(spec.disableCooldownScale())
          .addDamageReduction(DamageReduction.damageReduction().base(0.0F).factor(spec.damageFactor())
              .horizontalBlockingAngle(spec.horizontalAngle()).build())
          .build());
    }

    static void clear(ItemStack stack) {
      stack.resetData(DataComponentTypes.BLOCKS_ATTACKS);
    }
  }
}
