package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSoftCatch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Rift, second ability: Soft Catch cuts ender pearl landing damage on any block. */
public final class SoftPearl extends PairAbility<SoftPearl.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public SoftPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pink_wool"));
    requires(KineticsSoftCatch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !ENDER_PEARL.equals(e.damageType()) || !(e.entity() instanceof PlayerRef p)
        || getActiveLevel(p) <= 0 || KineticsKit.learned(KineticsSoftCatch.ID, p) <= 0) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double left = e.damage() * (1D - byLevel(getConfig().cutByLevel, use.level()));
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    KineticsSoftCatch.cushionFx(this, use.player(), use.player().location());
    return Outcome.INSTANT;
  }

  @ConfigDescription("Ender pearl landings take Soft Catch's cut on any block you land on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of ender pearl damage cut at levels 1, 2 and 3.", impact = "Higher values make pearls nearly painless.")
    double[] cutByLevel = {0.4D, 0.6D, 0.8D};
  }
}
