package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Blocking leading Hunter, first ability: hits your shield stops count as hits taken for the Hunter's instincts, giving
 * a shorter burst of regeneration, speed, strength and resistance, and the attacker is left on your Blood Trail.
 */
public final class GuardedInstinct extends ShieldAbility<GuardedInstinct.Config> {
  private static final List<Id> INSTINCTS = List.of(Id.minecraft("regeneration"), Id.minecraft("speed"),
      Id.minecraft("strength"), Id.minecraft("resistance"));
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb TRAIL = Rgb.of(0xB3202A);

  public GuardedInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(Math.round(getConfig().instinctTicks * byLevel(getConfig().durationShareByLevel, level)) * 50D, 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    int ticks = (int) Math.max(1L, Math.round(getConfig().instinctTicks * byLevel(getConfig().durationShareByLevel, use.level())));
    for (Id instinct : INSTINCTS) {
      EffectInstance held = p.effect(instinct);
      if (held == null || (!held.isInfinite() && held.durationTicks() < ticks)) {
        p.addEffect(EffectInstance.of(instinct, ticks, 0).withParticles(false));
      }
    }
    if (attacker != null && attacker.isValid()
        && !GuardFx.outline("blocking-guarded-instinct", p, attacker, TRAIL, getConfig().trailTicks)) {
      AdaptApi.scheduler().runEntity(attacker, () -> attacker.addEffect(EffectInstance.of(GLOWING, getConfig().trailTicks, 0)));
    }
    return Outcome.lasting(p, ticks);
  }

  @ConfigDescription("Blocked hits wake the Hunter's instincts for a shorter time and mark the attacker on your Blood Trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a Hunter's instinct lasts after a hit taken, the base of the shorter burst.", impact = "Higher values lengthen every burst.")
    int instinctTicks = 100;
    @ConfigDoc(value = "Share of that length a blocked hit gives at levels 1, 2 and 3.", impact = "Higher values keep the instincts longer.")
    double[] durationShareByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "Ticks the attacker glows on your Blood Trail.", impact = "Higher values track it longer.")
    int trailTicks = 200;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
