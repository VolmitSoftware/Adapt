package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Kinetics, second ability: a parry with a mace in hand primes it, and the next mace hit within a
 * moment lands as a smash from several blocks up with the mace's own enchantments and area knockback, without a fall.
 * The height is lent through {@link MaceSmash#forceHeight}: where the platform posts a pre-attack event vanilla scores
 * the smash, its Wind Burst and its knockback; elsewhere the bonus is added to the hit and this class plays the rest.
 */
public final class PrimedSmash extends ShieldAbility<PrimedSmash.Config> {
  private static final Id WIND_BURST = Id.minecraft("wind_burst");
  private static final Id HUM = Id.minecraft("block.beacon.ambient");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private static final long MILLIS_PER_TICK = 50L;
  private static final int PHASE_PRIMED = 0;
  private static final int PHASE_SMASH = 1;
  private final Map<UUID, Long> primes = playerState();
  private final Map<UUID, Armed> armed = playerState();

  public PrimedSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
    statLore(v, Format.f(MaceSmash.bonus(byLevel(getConfig().heightByLevel, level), 0), 0), 2);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 3);
  }

  /** Whether the player holds a live prime now. */
  public boolean primed(PlayerRef p) {
    Long until = primes.get(p.uuid());
    if (until == null) {
      return false;
    }
    if (AdaptApi.clock().millis() > until) {
      primes.remove(p.uuid(), until);
      return false;
    }
    return true;
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (!ItemKinds.isMace(defender.inventory().mainHand()) || !readyToFire(defender)) {
      return;
    }
    long window = getConfig().windowMillis;
    primes.put(defender.uuid(), AdaptApi.clock().millis() + window);
    GuardFx.cue(this, defender, BlockingDeclarations.CUE_PRIMED_SMASH, FxArgs.builder().integer("phase", PHASE_PRIMED)
            .integer("ticks", (int) (window / MILLIS_PER_TICK)).build(), FxPriority.COMBAT, FxKind.AESTHETIC, defender,
        (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.KINETICS_AIR, 4, 0.2D, 0.6F)
            .sound(HUM, 0.6F, 0.6F));
  }

  /** Paper and the mod loaders: lend the height before vanilla scores the mace hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      request(e.player(), target, false);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && !armed.containsKey(p.uuid())) {
      request(p, target, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void smashed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Armed smash = armed.get(p.uuid());
    if (smash == null || !smash.target().equals(target.uuid())) {
      return;
    }
    armed.remove(p.uuid());
    if (!e.isCancelled()) {
      fire(p, target, target.location(), false, smash);
    }
  }

  private void request(PlayerRef p, LivingRef target, boolean withoutPreAttack) {
    if (getActiveLevel(p) <= 0 || !primed(p) || !ItemKinds.isMace(p.inventory().mainHand())
        || !canDamageTarget(p, target) || !readyToFire(p)) {
      return;
    }
    double blocks = target instanceof PlayerRef ? getConfig().playerHeight : byLevel(getConfig().heightByLevel, getActiveLevel(p));
    primes.remove(p.uuid());
    if (MaceSmash.forceHeight(p, blocks)) {
      armed.put(p.uuid(), new Armed(target.uuid(), blocks, withoutPreAttack));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Armed smash = context(Armed.class);
    if (smash == null || target == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    if (smash.withoutPreAttack()) {
      smashEffects(p, target, p.inventory().mainHand());
    }
    Loc feet = target.location();
    GuardFx.cue(this, feet, BlockingDeclarations.CUE_PRIMED_SMASH, FxArgs.builder().integer("phase", PHASE_SMASH)
            .number("radius", c.smashRadius).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.KINETICS_IMPACT, c.smashRadius, 16, 0.9F)
            .dustBurst(SkillMaterial.BLOCKING_SLATE, 4, 0.3D, 0.7F)
            .sound(SMASH_HEAVY, 0.9F, 1.0F));
    GuardFx.packCard(this, feet.add(0D, 0.05D, 0D), p, PackLook.SHOCK_RING, SkillMaterial.KINETICS_IMPACT,
        c.smashRadius * 2D, Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)), 6, (PlayerRef viewer) -> true);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /**
   * What vanilla plays for a real smash, where the platform scored none: Wind Burst's launch, the area knockback round
   * the target, and Comet's shred and shockwave for a holder of Comet (its shred never on players).
   */
  private void smashEffects(PlayerRef p, LivingRef target, ItemRef mace) {
    Config c = getConfig();
    int windBurst = mace == null || mace.isEmpty() ? 0 : mace.enchantmentLevel(WIND_BURST);
    if (windBurst > 0) {
      FallGuard.arm(p, this, FallGuard.WIND_LAUNCH_MILLIS, false);
      p.setVelocity(p.velocity().withY(byLevel(c.windBurstLiftByLevel, windBurst)));
    }
    int thrown = 0;
    Loc at = target.location();
    for (EntityRef entity : target.world().entitiesIn(Box.around(at.position(), c.smashRadius, c.smashRadius, c.smashRadius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid())
            && !candidate.uuid().equals(target.uuid()))) {
      LivingRef near = (LivingRef) entity;
      if (thrown >= c.maxThrown || near.location().distanceSquared(at) > c.smashRadius * c.smashRadius
          || !TargetRules.harmable(this, p, near)) {
        continue;
      }
      if (KineticsWindburst.push(p, near, c.smashKnockback)) {
        thrown++;
      }
    }
    Comet comet = PairAbility.owned(Comet.ID, Comet.class);
    if (comet != null && comet.getActiveLevel(p) > 0) {
      if (!(target instanceof PlayerRef)) {
        comet.smash(p, target);
      }
      comet.shockwave(p, at, c.smashRadius, 0D);
    }
  }

  /** A lent smash waiting for its hit: the creature, the height and whether the platform posted no pre-attack. */
  record Armed(UUID target, double blocks, boolean withoutPreAttack) {
  }

  @ConfigDescription("After a parry with a mace in hand, your next mace hit within a moment lands as a smash from several blocks up, without falling.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Smash height at levels 1, 2 and 3, in blocks.", impact = "Higher values smash harder.")
    double[] heightByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Smash height against another player, in blocks.", impact = "Higher values smash players harder.")
    double playerHeight = 2D;
    @ConfigDoc(value = "Time after a parry in which a mace hit still smashes, in milliseconds.", impact = "Higher values give more time to swing.")
    long windowMillis = 1_500L;
    @ConfigDoc(value = "Radius of the smash's area knockback and ring, in blocks.", impact = "Higher values throw creatures from farther around the target.")
    double smashRadius = 3.5D;
    @ConfigDoc(value = "Knockback speed of the area knockback where the platform plays no smash.", impact = "Higher values throw creatures round the target farther.")
    double smashKnockback = 0.9D;
    @ConfigDoc(value = "Most creatures the area knockback throws where the platform plays no smash.", impact = "Higher values throw bigger crowds.")
    int maxThrown = 8;
    @ConfigDoc(value = "Upward launch of Wind Burst levels 1, 2 and 3 where the platform plays no smash.", impact = "Higher values launch you higher.")
    double[] windBurstLiftByLevel = {1.15D, 1.45D, 1.7D};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_500L, 3_000L};
    }
  }
}
