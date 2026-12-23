package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Nether, first ability: your field holds ghast fireballs, blaze fireballs and wither skulls in place,
 * and when it ends it sends them back at whoever fired them.
 */
public final class HeldFireballs extends PairAbility<HeldFireballs.Config> {
  private static final Id CUE = Id.adapt("chronos/held_fireballs");

  private static final Set<Id> NETHER_FIRE = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"),
      Id.minecraft("wither_skull"));
  private static final double DRIFT = 0.05D;
  private static final double FALLBACK_SPEED = 1D;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Map<StasisKit.Field, Catch> catches = new ConcurrentHashMap<>();

  public HeldFireballs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxReturnedByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 2);
  }

  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    Catch held = new Catch(field, owner, level);
    catches.put(field, held);
    held.task = AdaptApi.scheduler().repeatAt(field.center(), held::tick, 0L, 1L);
    field.onEnd(held::throwBack);
  }

  @Override
  public void unregister() {
    for (Catch held : catches.values()) {
      // Disable cancels scheduled work, so held shots are thrown here and now where this thread may.
      if (AdaptApi.scheduler().owns(held.field.center())) {
        held.throwBack();
      } else {
        AdaptApi.scheduler().runAt(held.field.center(), held::throwBack);
      }
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Sighting sighting = context(Sighting.class);
    Catch held = sighting == null ? null : sighting.held();
    if (held == null || held.field.ended()
        || held.shots.size() >= byLevel(getConfig().maxReturnedByLevel, use.level())
        || !sighting.crossing().stillThere()) {
      return Outcome.MISSED;
    }
    StasisKit.Crossing crossing = sighting.crossing();
    ProjectileRef fireball = crossing.projectile();
    Vec3 velocity = fireball.velocity();
    crossing.pullInside();
    // The base field stops shots under a lease of its own and gives back a zero velocity unless this one leaves another.
    TemporalFreezeRegistry.Lease lease = ChronosFidelity.hang(fireball, Math.max(1, held.field.ticks())) ? null
        : TemporalFreezeRegistry.acquire(fireball);
    double speed = Math.max(velocity.length(), lease == null ? 0D : lease.snapshot().velocity().length());
    held.shots.put(fireball.uuid(), new Shot(fireball, crossing.holdAt(), speed > 0.05D ? speed : FALLBACK_SPEED,
        fireball.shooter(), lease));
    if (lease == null) {
      EntityRef shooter = fireball.shooter();
      if (shooter != null && shooter.location().sameWorld(fireball.location())) {
        ChronosFidelity.line(use.player(), "held-fireball-" + fireball.uuid(), fireball.location(),
            shooter.location().add(0D, shooter.height() * 0.6D, 0D), ChronosFidelity.CHRONO, held.field.ticks());
      }
    } else {
      fireball.setVelocity(Vec3.ZERO);
    }
    cue(fireball.location(), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter cueFx) -> ChronosCues.closingRig(this, fireball.location(), use.player(), 0.8D));
    return Outcome.INSTANT;
  }

  static boolean netherFire(ProjectileRef projectile) {
    return projectile.has(EntityTrait.FIREBALL) && NETHER_FIRE.contains(projectile.type());
  }

  private final class Catch {
    private final StasisKit.Field field;
    private final PlayerRef owner;
    private final int level;
    private final Map<UUID, Shot> shots = new ConcurrentHashMap<>();
    private final StasisKit.ProjectileSweep sweep = new StasisKit.ProjectileSweep();
    private volatile TaskHandle task;

    private Catch(StasisKit.Field field, PlayerRef owner, int level) {
      this.field = field;
      this.owner = owner;
      this.level = level;
    }

    private void tick() {
      if (field.ended()) {
        throwBack();
        return;
      }
      for (Shot shot : shots.values()) {
        ProjectileRef fireball = shot.fireball();
        if (!fireball.isValid() || fireball.isDead()) {
          shots.remove(fireball.uuid());
          TemporalFreezeRegistry.forget(fireball.uuid());
          continue;
        }
        if (shot.lease() == null) {
          continue;
        }
        // A teleport clears the speed again as it completes, so one every tick would swallow the throw.
        if (fireball.location().distance(shot.at()) > DRIFT) {
          fireball.teleport(shot.at(), TeleportCause.PLUGIN);
        }
        TemporalFreezeRegistry.hold(fireball);
      }
      int remaining = Math.min(StasisKit.MAX_PINNED, byLevel(getConfig().maxReturnedByLevel, level) - shots.size());
      for (StasisKit.Crossing crossing : sweep.sample(field, remaining, (ProjectileRef projectile) -> netherFire(projectile)
          && !shots.containsKey(projectile.uuid()) && !owner.uuid().equals(projectile.shooterId()))) {
        fire(owner, null, crossing.observedAt(), false, new Sighting(this, crossing));
      }
    }

    private void throwBack() {
      if (catches.remove(field) == null) {
        return;
      }
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      double share = byLevel(getConfig().speedByLevel, level);
      for (Shot shot : shots.values()) {
        ProjectileRef fireball = shot.fireball();
        if (!fireball.isValid() || fireball.isDead()) {
          TemporalFreezeRegistry.forget(fireball.uuid());
          continue;
        }
        Vec3 heading = heading(shot);
        Vec3 thrown = heading.multiply(shot.speed() * share);
        if (shot.lease() == null) {
          ChronosTime.release(fireball);
          ChronosFidelity.line(owner, "held-fireball-" + fireball.uuid(), fireball.location(),
              fireball.location().add(heading.multiply(3D)), ChronosFidelity.CHRONO, 6);
          fireball.setVelocity(thrown);
        } else {
          TemporalFreezeRegistry.release(fireball, shot.lease(), thrown);
        }
        if (owner.isOnline()) {
          fireball.setShooter(owner);
        }
      }
      shots.clear();
    }

    /** Toward whoever fired the shot, or straight back where it came from when they are gone. */
    private Vec3 heading(Shot shot) {
      Loc from = shot.fireball().location();
      if (shot.shooter() instanceof LivingRef shooter && shooter.isValid() && !shooter.isDead()
          && shooter.location().sameWorld(from)) {
        Vec3 toward = shooter.eyeLocation().position().subtract(from.position());
        if (toward.lengthSquared() > 1.0E-6D) {
          return toward.normalize();
        }
      }
      Vec3 back = from.position().subtract(field.center().position());
      return back.lengthSquared() > 1.0E-6D ? back.normalize() : Vec3.UP;
    }
  }

  private record Sighting(Catch held, StasisKit.Crossing crossing) {
  }

  /** {@code lease} is null for a shot held by the platform's own stopped entity ticks. */
  private record Shot(ProjectileRef fireball, Loc at, double speed, EntityRef shooter,
                      @Nullable TemporalFreezeRegistry.Lease lease) {
  }

  @ConfigDescription("Your stasis field holds nether fireballs and wither skulls, then throws them back at the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most fireballs or skulls held and thrown back per field at levels 1, 2 and 3.", impact = "Higher values return more of a barrage.")
    int[] maxReturnedByLevel = {3, 5, 7};
    @ConfigDoc(value = "Share of a shot's speed it flies back at, at levels 1, 2 and 3.", impact = "Higher values hit the shooter sooner.")
    double[] speedByLevel = {0.5D, 0.75D, 1D};
  }
}
