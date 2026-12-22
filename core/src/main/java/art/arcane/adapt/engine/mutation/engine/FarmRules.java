package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.engine.xp.XpTuning;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/** The anti-farm rules behind {@code Mutations.farmed}, the farm checks of the engine and of upgrade XP. */
public final class FarmRules {
  private static final Set<Id> PLACED_AT_LAST_STAGE = Set.of(Id.minecraft("bamboo"), Id.minecraft("mangrove_propagule"));
  private static final DataKey<Byte> FARMED = DataKey.adapt("farmed", DataCodecs.BYTE);

  private FarmRules() {
  }

  /** A spawner, egg, bucket or bred mob, a minion, a grave mob, or the player's own pet. */
  public static boolean farmed(PlayerRef player, EntityRef entity) {
    return entity != null && !MobOrigin.paysKillReward(XpTuning.GLOBAL, player, entity);
  }

  /** A block a player placed, one broken and replaced in the deny window, or a crop grown with bone meal. */
  public static boolean farmed(BlockRef block) {
    return block != null
        && (XpProvenance.isPlayerPlaced(block) || XpProvenance.isReplaceDenied(block) || XpProvenance.isBonemealed(block));
  }

  /**
   * A crop grown with bone meal or by Adapt ({@code GrownLedger.markGrown}), or a placed plant that a player can place
   * already at its last stage. Other planted crops are always player-placed, so placement alone does not mark them.
   */
  public static boolean farmedHarvest(BlockRef crop) {
    return crop != null && (XpProvenance.isBonemealed(crop) || XpProvenance.isGrown(crop)
        || (PLACED_AT_LAST_STAGE.contains(crop.type()) && XpProvenance.isPlayerPlaced(crop)));
  }

  /** Marks the victim so every item it drops on death carries {@code adapt:farmed}. */
  public static void tagFarmed(LivingRef victim) {
    if (victim != null) {
      victim.data().set(FARMED, (byte) 1);
    }
  }

  /** Whether the item dropped from a victim marked with {@link #tagFarmed}; such items pay no exchange or study. */
  public static boolean farmedItem(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(FARMED);
  }

  /** Tags the drops of marked victims after every other drop change, so items added by abilities carry it too. */
  public static final class FarmedDrops {
    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityDeathEvent event) {
      if (!event.entity().data().has(FARMED)) {
        return;
      }
      List<ItemRef> drops = event.drops();
      for (int index = 0; index < drops.size(); index++) {
        ItemRef drop = drops.get(index);
        if (drop == null || drop.isEmpty()) {
          continue;
        }
        ItemRef tagged = drop.copy();
        tagged.data().set(FARMED, (byte) 1);
        drops.set(index, tagged);
      }
    }
  }
}
