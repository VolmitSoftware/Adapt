package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Trag'oul, first ability: each hit your shield blocks drains the attacker and heals you, as Will of
 * Pain drains, and a counter strike heals you for a share of what it dealt.
 */
public final class LeechingGuard extends ShieldAbility<LeechingGuard.Config> {
  public LeechingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"), Hook.BLOCK, Hook.COUNTER);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().willOfPainDrain * byLevel(getConfig().drainShareByLevel, level), 2), 1);
    statLore(v, Format.pc(byLevel(getConfig().counterHealByLevel, level), 0), 2);
    statLore(v, Format.f((getConfig().willOfPainDrain + getConfig().extraCap) * byLevel(getConfig().drainShareByLevel, level), 2), 3);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker), hit);
    }
  }

  @Override
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
    fire(defender, attacker, null, Mutations.farmed(defender, attacker), spend);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || p.health() >= p.maxHealth()) {
      return Outcome.MISSED;
    }
    CounterSpend spend = context(CounterSpend.class);
    double heal;
    if (spend != null) {
      heal = spend.dealt() * byLevel(getConfig().counterHealByLevel, use.level());
    } else {
      if (!canDamageTarget(p, attacker)) {
        return Outcome.MISSED;
      }
      EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
      double impact = hit == null ? 0D : Math.max(0D, hit.originalDamage() - 4D);
      double drain = getConfig().willOfPainDrain + Math.min(getConfig().extraCap, impact * getConfig().extraShare);
      heal = drain * byLevel(getConfig().drainShareByLevel, use.level());
      AdaptApi.scheduler().runEntity(attacker, () -> {
        if (attacker.isValid() && !attacker.isDead()) {
          AbilityDamage.deal(attacker, heal, p);
        }
      });
    }
    if (heal <= 0D) {
      return Outcome.MISSED;
    }
    p.setHealth(Math.min(p.maxHealth(), p.health() + heal));
    Loc from = attacker.location().add(0, 1D, 0);
    Loc to = p.location().add(0, 1D, 0);
    GuardFx.cue(this, from, BlockingDeclarations.CUE_STREAM, FxArgs.builder().vector("to", to.position()).build(),
        FxPriority.COMBAT, p, (FxEmitter emitter) -> GearRigs.streak(this, from, to.position(), Id.minecraft("red_stained_glass"), 0.08D, 8,
            FxKind.AESTHETIC, p, GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blocked hits drain the attacker to heal you, and counter strikes heal you for part of their damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Will of Pain's drain at its middle level, the base of the blocked-hit drain.", impact = "Higher values drain more per blocked hit.")
    double willOfPainDrain = 1.25D;
    @ConfigDoc(value = "Share of that drain each blocked hit takes at levels 1, 2 and 3.", impact = "Higher values heal more per blocked hit.")
    double[] drainShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of a counter strike's damage healed at levels 1, 2 and 3.", impact = "Higher values heal more from counters.")
    double[] counterHealByLevel = {0.15D, 0.25D, 0.35D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
    @ConfigDoc(value = "Extra drain per blocked damage point above four.", impact = "Higher values turn heavier blows into more healing.")
    double extraShare = 0.5D;
    @ConfigDoc(value = "Maximum extra drain before level scaling.", impact = "Higher values reward surviving very heavy blows.")
    double extraCap = 5D;
  }
}
