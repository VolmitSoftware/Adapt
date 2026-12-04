package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Chronos, third ability: every clean trophy kill banks stored time in the Time Lord bottle you carry,
 * the upgrade that stands in for Time in a Bottle; big game banks more.
 */
public final class CleanHour extends PairAbility<CleanHour.Config> {
  private static final Id SAND = Id.minecraft("sand");
  public CleanHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(TimeLord.ID, StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().secondsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().bigGameSecondsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0 && HunterKit.level(killer, TimeLord.ID) > 0
        && HunterKit.cleanKill(e, killer)) {
      fire(killer, null, null, Mutations.farmed(killer, e.entity()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    TimeLord lord = PairAbility.owned(TimeLord.ID, TimeLord.class);
    PlayerRef player = use.player();
    if (e == null || lord == null) {
      return Outcome.MISSED;
    }
    double credit = byLevel(getConfig().secondsByLevel, use.level())
        + (HunterBigGameHunter.isLargeQuarry(e.entity()) ? byLevel(getConfig().bigGameSecondsByLevel, use.level()) : 0D);
    double capacity = lord.getBottleCapacity(lord.getActiveLevel(player));
    for (int slot = 0; slot < player.inventory().size(); slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && ChronoTimeBottle.isBindableItem(item)) {
        double stored = ChronoTimeBottle.getStoredSeconds(item);
        if (stored >= capacity) {
          continue;
        }
        ChronoTimeBottle.setStoredSeconds(item, Math.min(capacity, stored + credit));
        player.inventory().setItem(slot, item);
        HunterFidelity.flyTo(AdaptApi.platform().host().items().create(SAND, 1),
            e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), player);
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Clean trophy kills bank stored time in the Time Lord bottle you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds banked per clean kill at levels 1, 2 and 3.", impact = "Higher values fill the bottle faster.")
    double[] secondsByLevel = {2D, 3D, 5D};
    @ConfigDoc(value = "Extra seconds banked for big game at levels 1, 2 and 3.", impact = "Higher values reward big game hunts more.")
    double[] bigGameSecondsByLevel = {10D, 8D, 6D};
  }
}
