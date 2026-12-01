package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chronos leading Rift, second ability: your ender pearl is caught the tick it enters your field, even one too fast
 * for the bubble's own pulse, and hangs there until the field ends or its hold runs out, then flies on.
 */
public final class PearlStasis extends PairAbility<PearlStasis.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final int TRACK_TICKS = 300;
  private static final int MAX_TRACKED_PER_OWNER = 4;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this);
  private final Map<UUID, Track> tracks = new ConcurrentHashMap<>();

  public PearlStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void landing(ProjectileHitEvent e) {
    fields.landing(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(ProjectileHitEvent e) {
    fields.landed(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!pearl.type().equals(ENDER_PEARL) || !(pearl.shooter() instanceof PlayerRef owner) || !fields.any()
        || getActiveLevel(owner) <= 0 || fields.live(owner.uuid()).isEmpty() || tracked(owner.uuid())
        >= MAX_TRACKED_PER_OWNER) {
      return;
    }
    Track track = new Track(owner, pearl);
    tracks.put(pearl.uuid(), track);
    track.task = AdaptApi.scheduler().repeatEntity(pearl, track::tick, 1L, 1L, track::forget);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
    for (Track track : tracks.values()) {
      if (track.owner.uuid().equals(e.player().uuid())) {
        track.release();
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Track track = context(Track.class);
    StasisKit.Field field = track == null ? null : fields.around(track.owner.uuid(), track.pearl.location());
    if (field == null || track.held) {
      return Outcome.MISSED;
    }
    ProjectileRef pearl = track.pearl;
    track.held = true;
    pearl.setGravity(false);
    pearl.setVelocity(Vec3.ZERO);
    field.onEnd(track::release);
    int holdTicks = byLevel(getConfig().holdTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(pearl, track::release, holdTicks);
    fx(pearl.location(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).ring(Particles.PORTAL, 0.5D, 10, 0.05D);
    return Outcome.lasting(pearl, holdTicks);
  }

  private int tracked(UUID ownerId) {
    int count = 0;
    for (Track track : tracks.values()) {
      count += track.owner.uuid().equals(ownerId) ? 1 : 0;
    }
    return count;
  }

  private final class Track {
    private final PlayerRef owner;
    private final ProjectileRef pearl;
    private final AtomicBoolean released = new AtomicBoolean();
    private volatile TaskHandle task;
    private volatile boolean held;
    private final Vec3 velocity;
    private final boolean gravity;
    private int age;

    /** Keeps the flight from the throw: the bubble's own pulse may zero it before this catch does. */
    private Track(PlayerRef owner, ProjectileRef pearl) {
      this.owner = owner;
      this.pearl = pearl;
      this.velocity = pearl.velocity();
      this.gravity = pearl.hasGravity();
    }

    private void tick() {
      if (!pearl.isValid() || pearl.isDead() || !owner.isOnline()) {
        forget();
        return;
      }
      if (held) {
        pearl.setVelocity(Vec3.ZERO);
        return;
      }
      if (++age > TRACK_TICKS) {
        forget();
        return;
      }
      if (fields.around(owner.uuid(), pearl.location()) != null) {
        fire(owner, null, pearl.location(), false, this);
      }
    }

    private void release() {
      if (!released.compareAndSet(false, true)) {
        return;
      }
      forget();
      if (!held || !pearl.isValid() || pearl.isDead()) {
        return;
      }
      FrozenMoment moment = StasisKit.frozenMoment();
      if (moment != null) {
        moment.stasis.forgetProjectile(pearl.uuid());
      }
      pearl.setGravity(gravity);
      pearl.setVelocity(velocity);
    }

    private void forget() {
      tracks.remove(pearl.uuid(), this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Your ender pearl hangs in your stasis field until it ends, then flies on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest a pearl is held, in ticks, at levels 1, 2 and 3.", impact = "Higher values let you arrive later.")
    int[] holdTicksByLevel = {120, 200, 320};
  }
}
