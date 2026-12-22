package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Kinetics, second ability: a Brickbat thrown while you move fast hits harder, the way Charge Lance
 * rewards a running spear. Standing throws are unchanged.
 */
public final class MomentumBrick extends PairAbility<MomentumBrick.Config> {
  private static final double TICKS_PER_SECOND = 20D;
  private final BrickbatHits hits = new BrickbatHits();

  public MomentumBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    BrickbatHits.onModded(Id.adapt("architect/momentum_brick"), this::seen);
    BrickbatHits.carriesMotion(Id.adapt("architect/momentum_brick"), (PlayerRef thrower) -> getActiveLevel(thrower) > 0 && bonus(thrower, getActiveLevel(thrower)) > 0D);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedPerDamageByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxDamageByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0 && bonus(hit.thrower(), getActiveLevel(hit.thrower())) > 0D) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double bonus = bonus(use.player(), use.level());
    LivingRef target = use.target();
    if (e == null || e.isCancelled() || target == null || bonus <= 0D || !TargetRules.harmable(this, use.player(), target)) {
      return Outcome.MISSED;
    }
    Vec3 direction = target.location().position().subtract(use.player().location().position());
    if (TargetRules.movable(use.player(), target) && Momentum.backed(target, direction)) {
      bonus *= getConfig().wallMultiplier;
      Roots.daze(this, target, getConfig().dazeTicks, use.player());
    } else {
      Momentum.drive(this, use.player(), target, direction, bonus * getConfig().pushPerDamage, 0.25D);
    }
    e.setDamage(e.damage() + bonus);
    cue(e.entity().location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.SPEED_STREAK), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** One damage per so many blocks a second of the thrower's speed, capped; 0 below one step. */
  double bonus(PlayerRef player, int level) {
    Vec3 movement = player.movement();
    Vec3 motion = player.velocity();
    double perTick = Math.max(Math.sqrt(movement.lengthSquared()), Math.sqrt(motion.lengthSquared()));
    double speed = perTick * TICKS_PER_SECOND;
    double steps = Math.floor(speed / byLevel(getConfig().speedPerDamageByLevel, level));
    return Math.min(byLevel(getConfig().maxDamageByLevel, level), steps);
  }

  @ConfigDescription("Running throws drive creatures backward. Hit one against a wall to double the speed bonus and daze it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier to the speed bonus when the target is against a wall.", impact = "Higher values reward pinning a creature against stone.")
    double wallMultiplier = 2D;
    @ConfigDoc(value = "Horizontal force for each bonus damage point.", impact = "Higher values push farther.")
    double pushPerDamage = 0.28D;
    @ConfigDoc(value = "Ticks creatures stay dazed after a wall impact.", impact = "Higher values give more time to follow up.")
    int dazeTicks = 40;
    @ConfigDoc(value = "Blocks a second of your speed per point of damage at levels 1, 2 and 3.", impact = "Lower values add damage at lower speeds.")
    double[] speedPerDamageByLevel = {2D, 1.5D, 1D};
    @ConfigDoc(value = "Most damage speed adds at levels 1, 2 and 3.", impact = "Higher values reward faster throws more.")
    double[] maxDamageByLevel = {3D, 4D, 5D};
  }
}
