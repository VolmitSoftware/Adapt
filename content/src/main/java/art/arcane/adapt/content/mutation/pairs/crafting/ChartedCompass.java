package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Crafting leading Discovery, first ability: crafting a compass points your compass at the nearest structure Sixth
 * Sense tracks. The platform cannot center a new map, so maps are left as they are.
 */
public final class ChartedCompass extends PairAbility<ChartedCompass.Config> {
  private static final Id COMPASS = Id.minecraft("compass");

  public ChartedCompass(MutationSlot slot) {
    super(slot, Config.class, COMPASS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (COMPASS.equals(e.currentItem().type()) && Refunds.takes(e) && getActiveLevel(player) > 0
        && Parents.learned(player, DiscoverySixthSense.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc found = nearest(player.location(), (int) Math.ceil(byLevel(getConfig().blocksByLevel, use.level()) / 16D));
    if (found == null) {
      return Outcome.MISSED;
    }
    player.setCompassTarget(found);
    return Outcome.INSTANT;
  }

  private @Nullable Loc nearest(Loc origin, int radiusChunks) {
    Loc best = null;
    int searched = 0;
    for (Id structure : DiscoveryStructures.SENSED) {
      if (searched++ >= getConfig().mostSearches) {
        break;
      }
      Loc found = origin.world().locateNearestStructure(origin, structure, radiusChunks, false);
      if (found != null && (best == null || found.distanceSquared(origin) < best.distanceSquared(origin))) {
        best = found;
      }
    }
    return best;
  }

  @ConfigDescription("A compass you craft points at the nearest structure Sixth Sense tracks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks searched for a structure at levels 1, 2 and 3.", impact = "Higher values find structures farther away and cost more to search.")
    double[] blocksByLevel = {500D, 1000D, 2000D};
    @ConfigDoc(value = "Structure kinds searched per craft, in Sixth Sense's order.", impact = "Higher values find more kinds and cost more.")
    int mostSearches = 4;
  }
}
