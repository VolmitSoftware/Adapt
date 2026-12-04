package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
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
 * Architect leading Agility, second ability: a Brickbat thrown while Wind Up carries you hits harder the closer you
 * run to top speed.
 */
public final class RunningBrickbat extends PairAbility<RunningBrickbat.Config> {
  private final BrickbatHits hits = new BrickbatHits();

  public RunningBrickbat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(AgilityWindUp.ID);
    BrickbatHits.onModded(Id.adapt("architect/running_brickbat"), this::seen);
    BrickbatHits.carriesMotion(Id.adapt("architect/running_brickbat"), (PlayerRef thrower) -> getActiveLevel(thrower) > 0 && speedShare(thrower) > 0D);
    BrickbatHits.onLaunch(Id.adapt("architect/running_brickbat"), this::launched);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0 && speedShare(hit.thrower()) > 0D) {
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

  private void launched(BrickbatHits.Launch launch) {
    if (getActiveLevel(launch.thrower()) > 0 && speedShare(launch.thrower()) > 0D) {
      Fx.attach(this, launch.flying(), FxCue.of(ArchitectDeclarations.Cues.BRICK_WAKE), FxKind.AESTHETIC, launch.thrower());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double share = speedShare(use.player());
    if (e == null || share <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (byLevel(getConfig().damageByLevel, use.level()) * share));
    cue(e.entity().location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.SPEED_STREAK), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .burst(Particles.CLOUD, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** How close the sprinting thrower is to Wind Up's top speed, 0 to 1; 0 without Wind Up or a sprint. */
  double speedShare(PlayerRef player) {
    AgilityWindUp windUp = owned(AgilityWindUp.ID, AgilityWindUp.class);
    if (windUp == null || Parents.level(windUp, player) <= 0 || !player.isSprinting()) {
      return 0D;
    }
    Vec3 movement = player.movement().withY(0D);
    double speed = Math.sqrt(movement.lengthSquared());
    double span = getConfig().topSpeed - getConfig().sprintSpeed;
    return span <= 0D ? 1D : Math.max(0D, Math.min(1D, (speed - getConfig().sprintSpeed) / span));
  }

  @ConfigDescription("Brickbat throws hit harder while Wind Up carries you near top speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added at full Wind Up speed at levels 1, 2 and 3.", impact = "Higher values make running throws hit harder.")
    double[] damageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Sprint speed in blocks per tick where the bonus starts.", impact = "Lower values give part of the bonus to a plain sprint.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Speed in blocks per tick that counts as Wind Up's top speed and gives the full bonus.", impact = "Lower values reach the full bonus sooner.")
    double topSpeed = 0.42D;
  }
}
