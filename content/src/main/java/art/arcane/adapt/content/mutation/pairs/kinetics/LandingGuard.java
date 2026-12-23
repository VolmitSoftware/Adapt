package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Blocking, first ability: a landed mace smash with a shield in the off hand leaves the shield guarding
 * the front by itself for a moment. Frontal hits are blocked the vanilla way, melee attackers are knocked back, the
 * creatures around the landing are slowed and the smash target takes extra damage.
 */
public final class LandingGuard extends PairAbility<LandingGuard.Config> {
  static final Id CUE = Id.adapt("kinetics/landing_guard");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id SLATE = Id.minecraft("polished_deepslate");
  private static final Id ANVIL_LAND = Id.minecraft("block.anvil.land");
  private static final Id SHIELD_BLOCK = Id.minecraft("item.shield.block");
  private final Map<UUID, Guard> guards = playerState();

  public LandingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().guardTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  /** Paper and the mod loaders: the smash attempt comes before its hit, so the bonus waits for that hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && ready(p)) {
      fire(p, e.target(), e.target().location(), false, new Smash(e.target(), null));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef target) {
      smashHit(p, target, e);
    }
    if (e.entity() instanceof PlayerRef defender && !guards.isEmpty()) {
      Guard guard = guards.get(defender.uuid());
      if (guard != null && AdaptApi.clock().tick() <= guard.until()) {
        guard(defender, e);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    int window = byLevel(c.guardTicksByLevel, level);
    double bonus = byLevel(c.bonusByLevel, level);
    long now = AdaptApi.clock().tick();
    if (smash.hit() != null) {
      smash.hit().setDamage(smash.hit().damage() * (1D + bonus));
      guards.put(p.uuid(), new Guard(now + window, null, 0D, 0L));
    } else {
      guards.put(p.uuid(), new Guard(now + window, smash.target().uuid(), bonus, now + c.bonusWaitTicks));
    }
    int slow = byLevel(c.slowTicksByLevel, level);
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), c.slowRadius, c.maxSlowed)) {
      foe.addEffect(EffectInstance.of(SLOWNESS, slow, c.slowAmplifier));
    }
    cue(p, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).integer("ticks", window)
            .number("radius", c.slowRadius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.KINETICS_IMPACT, c.slowRadius * 0.5D, 12, 0.9F)
            .dustBurst(SkillMaterial.BLOCKING_SLATE, 8, 0.35D, 0.8F)
            .sound(ANVIL_LAND, 0.5F, 0.9F));
    GearRigs.ward(this, p, GearRigs.WARD, SLATE, window, FxKind.FUNCTIONAL, p, GearRigs.EVERYONE);
    return Outcome.QUIET;
  }

  private boolean ready(PlayerRef p) {
    return getActiveLevel(p) > 0 && BlockingShields.isShield(p.inventory().offHand());
  }

  /**
   * Spigot posts no smash attempt, so Bukkit servers score the smash from its mace_smash hit; elsewhere this adds the
   * waiting bonus to the hit that follows the attempt.
   */
  private void smashHit(PlayerRef p, LivingRef target, EntityDamageByEntityEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      if (MACE_SMASH.equals(e.damageType()) && e.damage() > 0D && ItemKinds.isMace(p.inventory().mainHand()) && ready(p)) {
        fire(p, target, target.location(), false, new Smash(target, e));
      }
      return;
    }
    Guard guard = guards.get(p.uuid());
    if (guard == null || guard.bonusTarget() == null || !guard.bonusTarget().equals(target.uuid())) {
      return;
    }
    guards.put(p.uuid(), new Guard(guard.until(), null, 0D, 0L));
    if (AdaptApi.clock().tick() <= guard.bonusUntil()) {
      e.setDamage(e.damage() * (1D + guard.bonus()));
    }
  }

  /** Blocks a frontal hit through the vanilla shield path, honours an axe's disable and throws a melee attacker back. */
  private void guard(PlayerRef defender, EntityDamageByEntityEvent e) {
    LivingRef striker = e.cause() != DamageCause.PROJECTILE && e.damager() instanceof LivingRef living ? living : null;
    if (!BlockingShields.virtualGuard(this, defender, e, getConfig().guardConeDegrees)) {
      return;
    }
    if (striker != null && ItemKinds.isAxe(striker.equipment(EquipmentSlot.MAIN_HAND))) {
      defender.setCooldown(BlockingShields.SHIELD, Math.max(defender.cooldownTicks(BlockingShields.SHIELD),
          getConfig().axeDisableTicks));
    }
    if (striker != null) {
      BlockingBulwarkBash.shove(this, defender, striker, getConfig().knockbackBlocks, 0);
    }
    Vec3 toward = e.damager().location().position().subtract(defender.location().position()).withY(0D);
    cue(defender, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).vector("direction", toward).build()),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, defender, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 5, 0.2D, 0.7F)
            .sound(SHIELD_BLOCK, 0.8F, 1F));
  }

  /** A landed smash: the creature it hit and, on Bukkit servers, the mace_smash hit itself. */
  private record Smash(LivingRef target, @Nullable EntityDamageByEntityEvent hit) {
  }

  /** A live guard window, and the smash target still waiting for its bonus hit. */
  private record Guard(long until, @Nullable UUID bonusTarget, double bonus, long bonusUntil) {
  }

  @ConfigDescription("After a landed mace smash with a shield in your off hand, your shield guards your front for a moment by itself.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the shield guards your front after the smash at levels 1, 2 and 3, in ticks.", impact = "Higher values guard the landing longer.")
    int[] guardTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Slowness length on creatures around the landing at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the crowd slow longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Extra damage the smash target takes at levels 1, 2 and 3, as a share of the hit.", impact = "Higher values make the landing hit harder.")
    double[] bonusByLevel = {0.15D, 0.22D, 0.3D};
    @ConfigDoc(value = "Reach of the slow around the landing, in blocks.", impact = "Higher values slow creatures farther out.")
    double slowRadius = 5D;
    @ConfigDoc(value = "Most creatures slowed by one landing.", impact = "Higher values slow bigger crowds.")
    int maxSlowed = 16;
    @ConfigDoc(value = "Slowness strength, 0 for Slowness I.", impact = "Higher values slow the crowd more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Width of the guarded front, in degrees.", impact = "Higher values guard more of your sides.")
    double guardConeDegrees = 180D;
    @ConfigDoc(value = "How far a blocked melee attacker is thrown back, in blocks.", impact = "Higher values give more room after the landing.")
    double knockbackBlocks = 3D;
    @ConfigDoc(value = "How long an axe hit on the guard disables the shield, in ticks; vanilla's 5 seconds.", impact = "Higher values punish axes more.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Ticks after a smash attempt its hit must land in to take the extra damage.", impact = "Higher values tolerate a later hit.")
    int bonusWaitTicks = 10;
  }
}
