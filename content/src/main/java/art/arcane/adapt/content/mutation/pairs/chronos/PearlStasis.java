package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chronos leading Rift, second ability: a press stops every ender pearl you have in flight. They hang where they are
 * for the hold, then fly on with the momentum they had; a second press lets them go early. Without the mod the press is
 * swap hands while not sneaking, and only while one of your pearls is out.
 */
public final class PearlStasis extends PairAbility<PearlStasis.Config> {
  private static final Id CUE = Id.adapt("chronos/pearl_stasis");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  private final Map<UUID, Track> tracks = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;

  public PearlStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ChronosDeclarations.PEARL_STASIS, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    for (Track track : tracks.values()) {
      track.release();
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!pearl.type().equals(ENDER_PEARL) || !(pearl.shooter() instanceof PlayerRef owner)
        || getActiveLevel(owner) <= 0) {
      return;
    }
    owned(owner.uuid());
    tracks.put(pearl.uuid(), new Track(owner, pearl));
  }

  /** The gesture without the mod, or while the binding still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || player.isSneaking() || tracks.isEmpty()
        || !BindingRoute.vanilla(player, ChronosDeclarations.PEARL_STASIS) || getActiveLevel(player) <= 0) {
      return;
    }
    if (press(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    for (Track track : owned(e.player().uuid())) {
      track.release();
      track.forget();
    }
  }

  /** Lets held pearls go when there are any, else stops the ones in flight; true when the press did either. */
  private boolean press(PlayerRef player) {
    List<Track> mine = owned(player.uuid());
    List<Track> flying = new ArrayList<>();
    boolean resumed = false;
    for (Track track : mine) {
      if (track.held) {
        track.release();
        resumed = true;
      } else if (flying.size() < getConfig().maxPearls) {
        flying.add(track);
      }
    }
    if (resumed || flying.isEmpty()) {
      return resumed;
    }
    return fire(player, null, player.location(), false, flying);
  }

  @Override
  @SuppressWarnings("unchecked")
  public Outcome run(BlockUse use) {
    List<Track> flying = context(List.class);
    if (flying == null || flying.isEmpty()) {
      return Outcome.MISSED;
    }
    int holdTicks = byLevel(getConfig().holdTicksByLevel, use.level());
    ProjectileRef first = null;
    for (Track track : flying) {
      if (track.hold(holdTicks)) {
        first = first == null ? track.pearl : first;
      }
    }
    return first == null ? Outcome.MISSED : Outcome.lasting(first, holdTicks);
  }

  private List<Track> owned(UUID ownerId) {
    List<Track> found = new ArrayList<>();
    for (Track track : tracks.values()) {
      if (!track.owner.uuid().equals(ownerId)) {
        continue;
      }
      if (track.live()) {
        found.add(track);
      } else {
        track.forget();
      }
    }
    return found;
  }

  private final class Track {
    private final PlayerRef owner;
    private final ProjectileRef pearl;
    private final AtomicBoolean released = new AtomicBoolean();
    private volatile TaskHandle task;
    private volatile boolean held;
    private volatile boolean real;
    private Vec3 velocity = Vec3.ZERO;
    private boolean gravity = true;

    private Track(PlayerRef owner, ProjectileRef pearl) {
      this.owner = owner;
      this.pearl = pearl;
    }

    private boolean live() {
      return pearl.isValid() && !pearl.isDead() && owner.isOnline();
    }

    private String key() {
      return "pearl-stasis-" + pearl.uuid();
    }

    /** Stops the pearl for {@code ticks}, keeping the flight it has now to resume with. */
    private boolean hold(int ticks) {
      if (held || !live()) {
        return false;
      }
      held = true;
      velocity = pearl.velocity();
      gravity = pearl.hasGravity();
      real = StasisKit.freeze(pearl, ticks);
      if (!real) {
        pearl.setGravity(false);
        pearl.setVelocity(Vec3.ZERO);
        task = AdaptApi.scheduler().repeatEntity(pearl, this::keep, 1L, 1L, this::forget);
      }
      ChronosFidelity.outline(owner, key(), pearl, ChronosFidelity.CHRONO, ticks);
      ChronosFidelity.accent(PearlStasis.this, pearl, CUE, FxArgs.builder().number("ticks", ticks).build(), owner);
      AdaptApi.scheduler().runEntity(pearl, this::release, ticks);
      return true;
    }

    private void keep() {
      if (!live()) {
        forget();
        return;
      }
      pearl.setVelocity(Vec3.ZERO);
    }

    private void release() {
      if (!held || !released.compareAndSet(false, true)) {
        return;
      }
      forget();
      MarkPort.current().clearViewerKey(ChronosFidelity.MARKS, key(), owner.uuid());
      if (!pearl.isValid() || pearl.isDead()) {
        return;
      }
      FrozenMoment moment = StasisKit.frozenMoment();
      if (moment != null) {
        moment.stasis.forgetProjectile(pearl.uuid());
      }
      if (real) {
        StasisKit.release(pearl);
        return;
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

  @ConfigDescription("Press the Pearl Stasis key to stop your ender pearls in flight; they fly on when the hold ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long pearls hang, in ticks, at levels 1, 2 and 3.", impact = "Higher values let you arrive later.")
    int[] holdTicksByLevel = {120, 200, 320};
    @ConfigDoc(value = "Most pearls one press stops.", impact = "Higher values hold more pearls at once.")
    int maxPearls = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
