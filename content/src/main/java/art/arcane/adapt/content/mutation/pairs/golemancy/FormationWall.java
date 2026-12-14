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
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Blocking, second ability: golems guarding you in formation cut the damage of shots that pass
 * them on the way to you, as Shield Wall does for players behind a shield.
 */
public final class FormationWall extends PairAbility<FormationWall.Config> {
  private final Map<UUID, Double> slowed = new ConcurrentHashMap<>();
  public FormationWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    slowed.clear();
    super.unregister();
  }

  /** Where shots fly as bolts, a shot is read at launch and loses speed as it crosses the golem standing in its way. */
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
    for (ShotLines.Crossing crossing : ShotLines.ahead(shot, getConfig().wallWidth)) {
      PlayerRef owner = crossing.owner();
      if (crossing.golem().state().mode() != GolemMode.FOLLOW || getActiveLevel(owner) <= 0
          || (shooter != null && shooter.uuid().equals(owner.uuid()))
          || !ShotLines.beyond(shot, owner, crossing.along(), getConfig().wallWidth)) {
        continue;
      }
      Crossed crossed = new Crossed(shot, crossing.golem(), crossing.ticks());
      AdaptApi.scheduler().runEntity(owner, () -> fire(owner, null, crossing.golem().entity().location(), false, crossed));
      return;
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef owner) || !(e.damager() instanceof ProjectileRef shot)
        || getActiveLevel(owner) <= 0 || e.damage() <= 0D) {
      return;
    }
    Double cut = slowed.remove(shot.uuid());
    if (cut != null) {
      if (!shot.type().path().contains("arrow")) {
        e.setDamage(e.damage() * (1D - cut));
      }
      return;
    }
    EntityRef origin = shot.shooter() != null ? shot.shooter() : shot;
    if (wall(owner, origin) != null) {
      fire(owner, null, owner.location(), false, e);
    }
  }

  /** The shot slows as it passes the golem with a shield flash there; an arrow's lost speed is its lost damage. */
  private Outcome cross(PlayerRef owner, Crossed crossed, int level) {
    double cut = byLevel(getConfig().reductionByLevel, level);
    ProjectileRef shot = crossed.shot();
    if (slowed.size() > 256) {
      slowed.clear();
    }
    slowed.put(shot.uuid(), cut);
    MobRef golem = crossed.golem().entity();
    AdaptApi.scheduler().runEntity(shot, () -> {
      shot.setVelocity(shot.velocity().multiply(1D - cut));
      cue(golem.location().add(0, golem.height() * 0.6D, 0), new FxCue(GolemancyDeclarations.CUE_SHIELD_FLASH, FxArgs.builder()
          .vector("direction", shot.velocity().multiply(-1D)).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 5, 0.3D));
    }, Math.max(0L, crossed.ticks()));
    return Outcome.INSTANT;
  }

  @Override
  public Outcome run(BlockUse use) {
    Crossed crossed = context(Crossed.class);
    if (crossed != null) {
      return cross(use.player(), crossed, use.level());
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level())));
    cue(use.player().location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_FORMATION_BLOCK, FxArgs.builder()
            .vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.burst(Particles.CRIT, 5, 0.3D));
    return Outcome.INSTANT;
  }

  /** A following golem standing across the line from {@code origin} to the player, or null. */
  private @Nullable GolemHandle wall(PlayerRef owner, EntityRef origin) {
    if (!origin.location().sameWorld(owner.location())) {
      return null;
    }
    Vec3 to = owner.location().position();
    Vec3 from = origin.location().position();
    Vec3 line = to.subtract(from);
    double length = line.length();
    if (length < 1.0E-3D) {
      return null;
    }
    Vec3 unit = line.multiply(1D / length);
    double width = getConfig().wallWidth;
    for (GolemHandle golem : Golems.near(owner, getConfig().formationRadius,
        (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW)) {
      Vec3 at = golem.entity().location().position().subtract(from);
      double along = at.dot(unit);
      if (along <= 0D || along >= length) {
        continue;
      }
      Vec3 off = at.subtract(unit.multiply(along));
      if (Math.abs(off.x()) <= width && Math.abs(off.z()) <= width && Math.abs(off.y()) <= getConfig().wallHeight) {
        return golem;
      }
    }
    return null;
  }

  /** A shot read at launch that reaches {@code golem} after {@code ticks}. */
  private record Crossed(ProjectileRef shot, GolemHandle golem, int ticks) {
  }

  @ConfigDescription("Golems following you cut the damage of shots that pass them on the way to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a shot's damage taken away when it passes a golem at levels 1, 2 and 3.", impact = "Higher values make the wall safer to hide behind.")
    double[] reductionByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Blocks from you within which following golems form the wall.", impact = "Higher values count golems farther out.")
    double formationRadius = 8D;
    @ConfigDoc(value = "Sideways distance from a shot's path within which a golem blocks it, in blocks.", impact = "Higher values let golems cover wider angles.")
    double wallWidth = 1.2D;
    @ConfigDoc(value = "Height distance from a shot's path within which a golem blocks it, in blocks.", impact = "Higher values cover shots from above and below.")
    double wallHeight = 2.5D;
  }
}
