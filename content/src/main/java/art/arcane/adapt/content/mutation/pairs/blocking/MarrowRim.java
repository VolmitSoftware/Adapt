package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Blocking leading Trag'oul, second ability: a bone from your pack takes the wear a blocked hit puts on your shield. */
public final class MarrowRim extends PairAbility<MarrowRim.Config> {
  private static final List<Id> BONE = List.of(Id.minecraft("bone"));

  public MarrowRim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0 && p.inventory().contains(BONE.get(0), 1)
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    if (e == null || ShieldWear.spend(use.player(), BONE) == null) {
      return Outcome.MISSED;
    }
    e.setDamage(0);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A bone from your inventory can take the wear a blocked hit puts on your shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a bone takes the wear at levels 1, 2 and 3.", impact = "Higher values save more shield durability.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
  }
}
