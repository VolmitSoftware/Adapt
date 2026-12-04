package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemGathererCore;
import art.arcane.adapt.content.adaptation.hunter.HunterDropToInventory;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ListIterator;

/**
 * Hunter leading Golemancy, second ability: kill drops that Items Drop to Inventory cannot fit land at your nearest
 * Gatherer golem, which gathers them and carries them home.
 */
public final class GathererSpoils extends PairAbility<GathererSpoils.Config> {
  public GathererSpoils(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest_minecart"));
    requires(HunterDropToInventory.ID, GolemGathererCore.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || GolemKillCredit.isGolemKill(victim) || e.drops().isEmpty()
        || getActiveLevel(killer) <= 0 || HunterKit.level(killer, HunterDropToInventory.ID) <= 0
        || HunterKit.level(killer, GolemGathererCore.ID) <= 0) {
      return;
    }
    fire(killer, victim, null, Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    MobRef gatherer = e == null ? null : gatherer(use.player(), byLevel(getConfig().reachByLevel, use.level()));
    if (gatherer == null) {
      return Outcome.MISSED;
    }
    int handed = 0;
    ListIterator<ItemRef> drops = e.drops().listIterator();
    while (drops.hasNext()) {
      ItemRef drop = drops.next();
      if (drop == null || drop.isEmpty()) {
        continue;
      }
      int overflow = use.player().inventory().remainingAfterAdd(drop);
      if (overflow <= 0) {
        continue;
      }
      HunterFidelity.flyTo(drop.copyWithAmount(overflow), e.entity().location().add(0D, e.entity().height() * 0.5D, 0D),
          gatherer);
      gatherer.world().dropItem(gatherer.location().position(), drop.copyWithAmount(overflow));
      if (overflow >= drop.amount()) {
        drops.remove();
      } else {
        drops.set(drop.copyWithAmount(drop.amount() - overflow));
      }
      handed++;
    }
    return handed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static @Nullable MobRef gatherer(PlayerRef player, double reach) {
    for (GolemHandle handle : HunterKit.golems(player, reach)) {
      if (handle.core() == GolemCoreType.GATHERER) {
        return handle.entity();
      }
    }
    return null;
  }

  @ConfigDescription("Kill drops that do not fit your inventory land at your nearest Gatherer golem instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far your Gatherer golem may be at levels 1, 2 and 3, in blocks.", impact = "Higher values hand spoils to golems farther away.")
    double[] reachByLevel = {16D, 24D, 32D};
  }
}
