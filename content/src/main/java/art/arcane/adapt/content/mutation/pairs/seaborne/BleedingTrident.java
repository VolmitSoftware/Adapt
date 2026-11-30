package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Swords, third ability: thrown tridents start a Bloody Blade bleed on what they hit. */
public final class BleedingTrident extends PairAbility<BleedingTrident.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> {
  });

  public BleedingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().bleedMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    double perPulse = getConfig().damagePerPulse * byLevel(getConfig().shareByLevel, use.level());
    return bleed.start(target, use.player(), perPulse, SwordBleed.procCount(getConfig().bleedMillis))
        ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Thrown tridents start a Bloody Blade bleed on what they hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a full Bloody Blade bleed a thrown hit starts at levels 1, 2 and 3.", impact = "Higher values make thrown bleeds hurt more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage of each bleed pulse at full share; pulses land every 5 ticks.", impact = "Higher values make bleeds hurt more.")
    double damagePerPulse = 0.5D;
    @ConfigDoc(value = "How long a bleed lasts, in milliseconds.", impact = "Higher values make bleeds last longer.")
    long bleedMillis = 3_000L;
  }
}
