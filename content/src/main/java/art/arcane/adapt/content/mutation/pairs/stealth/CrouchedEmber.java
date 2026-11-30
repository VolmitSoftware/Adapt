package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Stealth leading Nether, third ability: a kill made while crouched gives you Fire Resistance. */
public final class CrouchedEmber extends PairAbility<CrouchedEmber.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  public CrouchedEmber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireResistanceMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, killer.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) Math.max(1L, byLevel(getConfig().fireResistanceMillisByLevel, use.level()) / 50L);
    EffectInstance current = player.effect(FIRE_RESISTANCE);
    if (current != null && current.durationTicks() >= ticks) {
      return Outcome.MISSED;
    }
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, ticks, 0).withParticles(false));
    fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .burst(Particles.FLAME, 6, 0.3D)
        .burst(Particles.SMOKE, 4, 0.25D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A kill made while crouched gives you Fire Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire Resistance given per crouched kill at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you fireproof longer after each kill.")
    long[] fireResistanceMillisByLevel = {5_000L, 10_000L, 15_000L};
  }
}
