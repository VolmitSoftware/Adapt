package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocking leading Herbalism, first ability: a melee hit you block sends bees from nearby at the attacker. They sting
 * it once and fly home; the sting is theirs to give, so no bee dies of it.
 */
public final class HiveGuard extends ShieldAbility<HiveGuard.Config> {
  private static final int HOME_TICKS = 60;
  private static final Id BEE = Id.minecraft("bee");
  private static final Id POISON = Id.minecraft("poison");

  public HiveGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().beesByLevel, level), 0), 1);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid() || !canDamageTarget(p, attacker)) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().beesByLevel, use.level());
    double radius = getConfig().beeRadius;
    List<MobRef> bees = new ArrayList<>();
    for (EntityRef near : p.nearbyEntities(radius, radius, radius)) {
      if (bees.size() >= most) {
        break;
      }
      if (near instanceof MobRef bee && BEE.equals(bee.type()) && bee.isValid() && !bee.isDead()) {
        bees.add(bee);
      }
    }
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    for (MobRef bee : bees) {
      Loc home = bee.location();
      int delay = getConfig().stingDelayTicks;
      GuardFx.tether(this, bee, attacker, BlockingDeclarations.CUE_SWARM, null, p, (FxEmitter none) -> {
      });
      AdaptApi.scheduler().runEntity(bee, () -> BeeFlight.fly(bee, attacker::location, getConfig().flightSpeed,
          getConfig().stingReach * 0.8D, delay));
      AdaptApi.scheduler().runEntity(attacker, () -> sting(p, bee, attacker), getConfig().stingDelayTicks);
      AdaptApi.scheduler().runEntity(bee, () -> BeeFlight.fly(bee, () -> home, getConfig().flightSpeed, 1D, HOME_TICKS),
          getConfig().stingDelayTicks + 1L);
    }
    return Outcome.INSTANT;
  }

  private void sting(PlayerRef p, MobRef bee, LivingRef attacker) {
    if (!attacker.isValid() || attacker.isDead() || !bee.isValid() || !bee.location().sameWorld(attacker.location())
        || bee.location().distanceSquared(attacker.location()) > getConfig().stingReach * getConfig().stingReach) {
      return;
    }
    attacker.setNoDamageTicks(0);
    AbilityDamage.deal(attacker, getConfig().stingDamage, p);
    attacker.addEffect(EffectInstance.of(POISON, getConfig().poisonTicks, 0));
    fx(attacker.location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_BEE_STING, 0.8F, 1F);
  }

  @ConfigDescription("Melee hits you block send nearby bees at the attacker to sting it once and fly home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bees sent per blocked hit at levels 1, 2 and 3.", impact = "Higher values sting harder.")
    int[] beesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around you bees answer from.", impact = "Higher values call bees from farther away.")
    double beeRadius = 16D;
    @ConfigDoc(value = "Ticks a bee flies before it stings.", impact = "Lower values sting sooner.")
    int stingDelayTicks = 20;
    @ConfigDoc(value = "Blocks from the attacker a bee must reach to sting.", impact = "Higher values let distant bees sting.")
    double stingReach = 3D;
    @ConfigDoc(value = "Damage of one sting.", impact = "Higher values make stings hurt more.")
    double stingDamage = 2D;
    @ConfigDoc(value = "Ticks of poison one sting gives.", impact = "Higher values poison longer.")
    int poisonTicks = 60;
    @ConfigDoc(value = "Speed the bees fly at.", impact = "Higher values fly faster.")
    double flightSpeed = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 4_000L, 3_000L};
    }
  }
}
