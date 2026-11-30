package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Unarmed, third ability: a crouched bare hand kill pays Second Wind alongside Umbral Recovery and
 * stretches any Invisibility you have.
 */
public final class QuietRecovery extends PairAbility<QuietRecovery.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  public QuietRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_stew"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().invisibilityMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    PlayerRef direct = killer == null ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (direct == null || !direct.uuid().equals(killer.uuid()) || getActiveLevel(killer) <= 0
        || !killer.inventory().mainHand().isEmpty()) {
      return;
    }
    fire(killer, e.entity(), killer.location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef victim = use.target();
    boolean paid = false;
    if (victim != null && UnarmedSecondWind.claim(victim)) {
      UnarmedSecondWind.restore(player, getConfig().secondWindFood, getConfig().secondWindSaturation,
          getConfig().secondWindRegenTicks, 0);
      paid = true;
    }
    EffectInstance invisible = player.effect(INVISIBILITY);
    if (invisible != null && !invisible.isInfinite()) {
      int stretched = Math.min(getConfig().maxInvisibilityTicks,
          invisible.durationTicks() + (int) (byLevel(getConfig().invisibilityMillisByLevel, use.level()) / 50L));
      if (stretched > invisible.durationTicks()) {
        player.addEffect(EffectInstance.of(INVISIBILITY, stretched, invisible.amplifier()).withParticles(false).withIcon(false));
        paid = true;
      }
    }
    if (!paid) {
      return Outcome.MISSED;
    }
    fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player).burst(Particles.SMOKE, 6, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A crouched bare hand kill pays Second Wind and stretches your Invisibility.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Invisibility added per crouched bare hand kill at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you hidden longer.")
    long[] invisibilityMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Longest Invisibility the stretch can reach, in ticks.", impact = "Caps how long a chain of kills keeps you invisible.")
    int maxInvisibilityTicks = 1200;
    @ConfigDoc(value = "Hunger points the Second Wind gives back.", impact = "Higher values feed you more per kill.")
    int secondWindFood = 2;
    @ConfigDoc(value = "Saturation the Second Wind gives back.", impact = "Higher values keep you full longer.")
    double secondWindSaturation = 1.5D;
    @ConfigDoc(value = "Regeneration the Second Wind gives, in ticks.", impact = "Higher values heal you more after the kill.")
    int secondWindRegenTicks = 60;
  }
}
