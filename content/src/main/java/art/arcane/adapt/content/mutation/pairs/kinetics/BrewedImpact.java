package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Kinetics leading Brewing, first ability: Swiftness counts toward Charge Lance, and Jump Boost adds height to smashes. */
public final class BrewedImpact extends PairAbility<BrewedImpact.Config> {
  private static final Id CUE_BURST = Id.adapt("kinetics/brewed_burst");
  private static final Rgb SWIFT = new Rgb(51, 235, 255);
  private static final Rgb LEAPING = new Rgb(253, 255, 132);
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id DENSITY = Id.minecraft("density");
  private final Set<EntityDamageByEntityEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

  public BrewedImpact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().swiftnessShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().blocksPerJumpLevelByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())) {
      if (e.damage() > 0D && e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef target
          && ItemKinds.isMace(p.inventory().mainHand()) && getActiveLevel(p) > 0 && p.hasEffect(JUMP_BOOST) && handled.add(e)) {
        fire(p, target, p.location(), false, new Smash(e, p.fallDistance()));
      }
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && combat.attacker().hasEffect(SPEED) && KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) > 0) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && p.hasEffect(JUMP_BOOST)) {
      fire(p, e.target(), p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Smash smash = context(Smash.class);
    if (smash != null) {
      EffectInstance jump = p.effect(JUMP_BOOST);
      if (jump == null) {
        return Outcome.MISSED;
      }
      double extra = extraFall(jump, use.level());
      double bonus = smashBonus(smash.fall() + extra) - smashBonus(smash.fall());
      bonus += 0.5D * p.inventory().mainHand().enchantmentLevel(DENSITY) * extra;
      smash.damage().setDamage(smash.damage().damage() + bonus);
      burst(p, p.location().add(0D, 0.2D, 0D), LEAPING, Vec3.UP);
      return Outcome.INSTANT;
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit != null) {
      EffectInstance speed = p.effect(SPEED);
      if (speed == null) {
        return Outcome.MISSED;
      }
      double extraSpeed = getConfig().sprintSpeed * getConfig().swiftnessPerLevel * (speed.amplifier() + 1)
          * byLevel(getConfig().swiftnessShareByLevel, use.level());
      double bonus = KineticsChargeLance.chargeBonus(extraSpeed, 0D, getConfig().speedFactor, getConfig().bonusCap);
      hit.setDamage(hit.damage() * (1D + bonus));
      burst(p, hit.entity().location().add(0D, hit.entity().height() * 0.5D, 0D), SWIFT, p.location().direction().withY(0D));
      return Outcome.INSTANT;
    }
    EffectInstance jump = p.effect(JUMP_BOOST);
    if (context(EntityAttemptSmashAttackEvent.class) == null || jump == null) {
      return Outcome.MISSED;
    }
    p.setFallDistance((float) (p.fallDistance() + extraFall(jump, use.level())));
    burst(p, p.location().add(0D, 0.2D, 0D), LEAPING, Vec3.UP);
    return Outcome.INSTANT;
  }

  private double extraFall(EffectInstance jump, int level) {
    return (jump.amplifier() + 1) * byLevel(getConfig().blocksPerJumpLevelByLevel, level);
  }

  private static double smashBonus(double fall) {
    return 4D * Math.min(fall, 3D) + 2D * Math.max(0D, Math.min(fall, 8D) - 3D) + Math.max(0D, fall - 8D);
  }

  private record Smash(EntityDamageByEntityEvent damage, double fall) {
  }

  private void burst(PlayerRef p, Loc at, Rgb tint, Vec3 direction) {
    cue(at, new FxCue(CUE_BURST, KineticsKit.args(this).color("tint", tint).vector("direction", direction).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> { });
  }

  @ConfigDescription("Swiftness counts toward Charge Lance's spear bonus, and Jump Boost adds height to your mace smashes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Swiftness speed Charge Lance counts at levels 1, 2 and 3.", impact = "Higher values make Swiftness hit harder.")
    double[] swiftnessShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Smash height added per Jump Boost level at levels 1, 2 and 3, in blocks.", impact = "Higher values make Jump Boost smashes hit harder.")
    int[] blocksPerJumpLevelByLevel = {1, 2, 3};
    @ConfigDoc(value = "Sprint speed Swiftness builds on, in blocks per tick.", impact = "Higher values count Swiftness as faster.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Speed each Swiftness level adds, as a share.", impact = "Matches vanilla Swiftness at 0.2.")
    double swiftnessPerLevel = 0.2D;
    @ConfigDoc(value = "Speed bonus per block per tick, as Charge Lance counts it.", impact = "Higher values make speed worth more.")
    double speedFactor = 2D;
    @ConfigDoc(value = "Most bonus from Swiftness, as a share of damage.", impact = "Higher values allow harder Swiftness hits.")
    double bonusCap = 0.5D;
  }
}
