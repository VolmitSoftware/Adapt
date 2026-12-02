package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Agility, second ability: golems following you or on guard can slide aside from arrows and
 * tridents, and turn toward the shooter.
 */
public final class SidestepFrames extends PairAbility<SidestepFrames.Config> {
  private static final int SLIDE_TICKS = 6;
  private final Golems.Cooldowns golems = new Golems.Cooldowns();
  private final Map<UUID, Dodge> dodging = new ConcurrentHashMap<>();

  public SidestepFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().dodgeChanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    dodging.clear();
    super.unregister();
  }

  /** Where shots fly as bolts, each golem reads an incoming shot at launch and slides aside before it lands. */
  @Handle(priority = EventPriority.MONITOR)
  public void launched(ProjectileLaunchEvent e) {
    if (e.isCancelled() || !BoltPort.current().available()) {
      return;
    }
    ProjectileRef shot = e.projectile();
    AdaptApi.scheduler().runEntity(shot, () -> read(shot), 1L);
  }

  void read(ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    long now = System.currentTimeMillis();
    for (ShotLines.Crossing crossing : ShotLines.ahead(shot, getConfig().readWidth)) {
      GolemHandle golem = crossing.golem();
      PlayerRef owner = crossing.owner();
      if (shooter != null && (shooter.uuid().equals(owner.uuid()) || Golems.of(shooter).isPresent())) {
        continue;
      }
      int level = getActiveLevel(owner);
      if (level <= 0 || !onDuty(golem) || !golems.ready(golem.id(), now)
          || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().dodgeChanceByLevel, level)) {
        continue;
      }
      Dodge dodge = new Dodge(shot.uuid(), golem.entity(), shot.velocity(), crossing.offset(), crossing.ticks(),
          now + (crossing.ticks() + SLIDE_TICKS * 2L) * 50L);
      LivingRef target = shooter instanceof LivingRef living ? living : null;
      AdaptApi.scheduler().runEntity(owner, () -> fire(owner, target, golem.entity().location(), false, dodge));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    if (BoltPort.current().available()) {
      Dodge dodge = dodging.get(e.entity().uuid());
      if (dodge != null && dodge.shot().equals(shot.uuid()) && System.currentTimeMillis() <= dodge.until()) {
        e.setCancelled(true);
      }
      return;
    }
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || !onDuty(hit.golem())) {
      return;
    }
    int level = getActiveLevel(hit.owner());
    long now = System.currentTimeMillis();
    if (level <= 0 || !golems.ready(hit.golem().id(), now)
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().dodgeChanceByLevel, level)) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), false, e);
  }

  /** Slides the golem off the shot's line a few ticks before it arrives. */
  private Outcome slide(PlayerRef owner, Dodge dodge, int level) {
    MobRef golem = dodge.golem();
    Golems.of(golem).ifPresent((GolemHandle handle) -> golems.start(handle.id(), System.currentTimeMillis(),
        byLevel(getConfig().golemCooldownMillisByLevel, level)));
    long now = System.currentTimeMillis();
    dodging.values().removeIf((Dodge old) -> old.until() < now);
    dodging.put(golem.uuid(), dodge);
    Vec3 flight = dodge.flight();
    Vec3 side = new Vec3(-flight.z(), 0D, flight.x());
    if (side.length() < 1.0E-3D) {
      return Outcome.MISSED;
    }
    Vec3 away = side.normalize().multiply(side.dot(dodge.offset()) < 0D ? -1D : 1D);
    long delay = Math.max(0L, dodge.ticks() - getConfig().leadTicks);
    AdaptApi.scheduler().runEntity(golem, () -> {
      golem.setVelocity(golem.velocity().add(away.multiply(getConfig().nudge * getConfig().slideBoost)));
      cue(golem.location(), new FxCue(GolemancyDeclarations.CUE_SKID, FxArgs.builder().vector("direction", away).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter emitter) -> emitter.burst(Particles.CLOUD, 6, 0.4D));
    }, delay);
    return Outcome.INSTANT;
  }

  @Override
  public Outcome run(BlockUse use) {
    Dodge dodge = context(Dodge.class);
    if (dodge != null) {
      return slide(use.player(), dodge, use.level());
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef shooter = use.target();
    if (e == null || !(e.entity() instanceof MobRef golem) || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    Golems.of(golem).ifPresent((GolemHandle handle) -> golems.start(handle.id(), System.currentTimeMillis(),
        byLevel(getConfig().golemCooldownMillisByLevel, use.level())));
    e.setCancelled(true);
    Vec3 flight = shot.velocity();
    Vec3 side = new Vec3(-flight.z(), 0D, flight.x());
    if (side.length() > 1.0E-3D) {
      golem.setVelocity(golem.velocity().add(side.normalize().multiply(getConfig().nudge)));
    }
    if (shooter != null) {
      golem.lookAt(shooter.eyeLocation());
    }
    cue(golem.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_SIDESTEP, FxArgs.builder().vector("direction", side)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx.burst(Particles.CLOUD, 6, 0.4D));
    return Outcome.INSTANT;
  }

  private static boolean onDuty(GolemHandle handle) {
    return handle.state().mode() == GolemMode.FOLLOW || Golems.runs(handle, GolemCoreType.GUARDIAN);
  }

  /** A dodge read at launch: the shot, the golem, the shot's flight, the golem's side of its line, ticks to arrival. */
  private record Dodge(UUID shot, MobRef golem, Vec3 flight, Vec3 offset, int ticks, long until) {
  }

  @ConfigDescription("Golems following you or on guard can slide aside from arrows and tridents.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a golem slips a shot at levels 1, 2 and 3. 0.15 is 15%.", impact = "Higher values make golems dodge more shots.")
    double[] dodgeChanceByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Time each golem waits between two dodges at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let golems dodge in quick succession.")
    long[] golemCooldownMillisByLevel = {3_000L, 2_000L, 1_000L};
    @ConfigDoc(value = "Sideways speed of the dodge.", impact = "Higher values slide golems farther aside.")
    double nudge = 0.35D;
    @ConfigDoc(value = "Blocks from a shot's line within which a golem reads it as incoming, where shots fly as bolts.", impact = "Higher values make golems react to near misses.")
    double readWidth = 1.2D;
    @ConfigDoc(value = "Ticks before a read shot arrives that the golem starts its slide.", impact = "Higher values start the slide earlier.")
    int leadTicks = 3;
    @ConfigDoc(value = "How much stronger a read slide is than the hit-time nudge.", impact = "Higher values slide golems farther from read shots.")
    double slideBoost = 1.6D;
  }
}
