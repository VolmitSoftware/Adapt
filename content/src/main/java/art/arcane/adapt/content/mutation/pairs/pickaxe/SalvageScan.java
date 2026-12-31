package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Set;

/** Pickaxes leading Seaborne, second ability: a Quarry Sense scan under water also outlines sunken chests and barrels. */
public final class SalvageScan extends PairAbility<SalvageScan.Config> {
  static final Set<Id> CONTAINERS = Set.of(Id.minecraft("chest"), Id.minecraft("trapped_chest"), Id.minecraft("barrel"));
  private static final Rgb GOLD = new Rgb(230, 180, 60);

  public SalvageScan(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
    requires(PickaxeSignals.QUARRY_SENSE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().containersByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !player.isInWater() || !PickaxeSignals.quarryScan(e)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PickaxeSignals.reveal(this, player, getConfig().radius, byLevel(getConfig().containersByLevel, use.level()),
        CONTAINERS::contains, getConfig().glowTicks, (Id type) -> GOLD);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.protectionProbe()) {
      PickaxeSignals.clearShown(this, e);
    }
  }

  @ConfigDescription("A Quarry Sense scan under water also outlines sunken chests and barrels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most containers outlined at levels 1, 2 and 3.", impact = "Higher values show more of a wreck.")
    int[] containersByLevel = {4, 7, 10};
    @ConfigDoc(value = "Radius of the container scan in blocks.", impact = "Higher values find wrecks farther away but scan more blocks.")
    int radius = 24;
    @ConfigDoc(value = "Ticks the container outlines last.", impact = "Higher values keep them shown longer.")
    int glowTicks = 200;
  }
}
