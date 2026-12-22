package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.UseEffects;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Remaining use ticks through Paper's active item API and the 26.x use_effects component through Paper's data
 * components. Use speed scaling stays unavailable on Bukkit: {@link #available()} is false and content keeps its own
 * timers.
 */
public final class BukkitUseTimePort implements UseTimePort {
  private static volatile boolean remainingSupported = true;
  private static volatile boolean useEffectsSupported = true;

  @Override
  public boolean setUseRemaining(PlayerRef player, int ticks) {
    if (player == null || !player.isOnline() || !remainingSupported) {
      return false;
    }
    Player handle = BukkitRefs.player(player);
    try {
      if (!handle.hasActiveItem()) {
        return false;
      }
      handle.setActiveItemRemainingTime(Math.max(1, ticks));
      return true;
    } catch (NoSuchMethodError absent) {
      remainingSupported = false;
      return false;
    }
  }

  @Override
  public boolean stampUseEffects(ItemRef item, double speedMultiplier, boolean canSprint) {
    if (item == null || item.isEmpty() || !Double.isFinite(speedMultiplier) || !useEffectsSupported) {
      return false;
    }
    ItemStack stack = BukkitRefs.item(item);
    try {
      Paper.stamp(stack, (float) Math.max(0.0D, Math.min(1.0D, speedMultiplier)), canSprint);
      return true;
    } catch (NoClassDefFoundError | NoSuchMethodError | NoSuchFieldError absent) {
      useEffectsSupported = false;
      return false;
    }
  }

  @Override
  public void clearUseEffects(ItemRef item) {
    if (item == null || item.isEmpty() || !useEffectsSupported) {
      return;
    }
    try {
      Paper.clear(BukkitRefs.item(item));
    } catch (NoClassDefFoundError | NoSuchMethodError | NoSuchFieldError absent) {
      useEffectsSupported = false;
    }
  }

  /** Loaded only when a stamp is asked for, so servers without the component API never resolve it. */
  private static final class Paper {
    private Paper() {
    }

    static void stamp(ItemStack stack, float speedMultiplier, boolean canSprint) {
      UseEffects current = stack.getData(DataComponentTypes.USE_EFFECTS);
      boolean vibrations = current == null || current.interactVibrations();
      stack.setData(DataComponentTypes.USE_EFFECTS, UseEffects.useEffects().speedMultiplier(speedMultiplier)
          .canSprint(canSprint).interactVibrations(vibrations).build());
    }

    static void clear(ItemStack stack) {
      stack.resetData(DataComponentTypes.USE_EFFECTS);
    }
  }
}
