package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chronos leading Seaborne, first ability: a field opened in water stops it. Water inside stops flowing, mobs in it
 * cannot swim or ride currents and bubble columns, and tridents hang in place, for part of the field's time.
 */
public final class StoppedTide extends PairAbility<StoppedTide.Config> {
  private static final Id CUE = Id.adapt("chronos/stopped_tide");

  private static final Id WATER = Id.minecraft("water");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final int PULSE_TICKS = 2;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Set<Tide> tides = ConcurrentHashMap.newKeySet();

  public StoppedTide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().heldShareByLevel, level), 0), 1);
  }

  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner != null && inWater(field.center())) {
      fire(owner, null, field.center(), false, field);
    }
  }

  @Override
  public void unregister() {
    for (Tide tide : tides) {
      // Disable cancels scheduled work, so held tridents are let go here and now where this thread may.
      if (AdaptApi.scheduler().owns(tide.field.center())) {
        tide.stop();
      } else {
        AdaptApi.scheduler().runAt(tide.field.center(), tide::stop);
      }
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockFromToEvent e) {
    if (tides.isEmpty() || !e.block().type().equals(WATER)) {
      return;
    }
    Loc from = e.block().center();
    for (Tide tide : tides) {
      if (tide.field.contains(from) || tide.field.contains(e.toBlock().center())) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    StasisKit.Field field = context(StasisKit.Field.class);
    if (field == null || field.ended()) {
      return Outcome.MISSED;
    }
    int heldTicks = (int) Math.max(1L, Math.round(field.ticks() * byLevel(getConfig().heldShareByLevel, use.level())));
    Tide tide = new Tide(field, use.player(), heldTicks);
    tides.add(tide);
    tide.stilled = TimePort.current().scaleFluids(field.center(), field.radius(), 0D, heldTicks);
    tide.task = AdaptApi.scheduler().repeatAt(field.center(), tide::tick, 0L, 1L);
    field.onEnd(tide::stop);
    double radius = field.radius();
    FxArgs size = FxArgs.builder().number("radius", radius).number("inner", radius * 0.35D)
        .number("mid", radius * 0.6D).number("outer", radius * 0.82D).number("edge", radius * 0.95D).build();
    cue(field.center(), new FxCue(CUE, size), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.BUBBLE, 6, radius * 0.3D, 0.1D, radius * 0.3D, 0D, 0D);
          ChronosCues.tideRig(this, field.center(), use.player(), radius);
        });
    return Outcome.lasting(use.player(), heldTicks);
  }

  static boolean inWater(Loc at) {
    return at.world().blockAt(at.blockX(), at.blockY(), at.blockZ()).type().equals(WATER)
        || at.world().blockAt(at.blockX(), at.blockY() + 1, at.blockZ()).type().equals(WATER);
  }

  private final class Tide {
    private final StasisKit.Field field;
    private final PlayerRef owner;
    private final Map<UUID, Held> tridents = new ConcurrentHashMap<>();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final StasisKit.ProjectileSweep sweep = new StasisKit.ProjectileSweep();
    private volatile TaskHandle task;
    private volatile boolean stilled;
    private int ticksLeft;
    private int age;

    private Tide(StasisKit.Field field, PlayerRef owner, int ticks) {
      this.field = field;
      this.owner = owner;
      this.ticksLeft = ticks;
    }

    private void tick() {
      if (field.ended() || ticksLeft <= 0) {
        stop();
        return;
      }
      if (age++ % PULSE_TICKS == 0) {
        pulse();
      }
      int remaining = StasisKit.MAX_PINNED - tridents.size();
      for (StasisKit.Crossing crossing : sweep.sample(field, remaining, (ProjectileRef projectile) ->
          projectile.type().equals(TRIDENT) && !tridents.containsKey(projectile.uuid()))) {
        if (!crossing.stillThere()) {
          continue;
        }
        ProjectileRef trident = crossing.projectile();
        // One the base field stopped first is at rest here; the shared snapshot has the speed it came in at.
        Vec3 velocity = TemporalFreezeRegistry.isFrozen(trident) ? null : trident.velocity();
        crossing.pullInside();
        TemporalFreezeRegistry.Lease lease = ChronosFidelity.hang(trident, ticksLeft) ? null
            : TemporalFreezeRegistry.acquire(trident);
        tridents.put(trident.uuid(), new Held(trident, velocity, lease));
        if (lease != null) {
          TemporalFreezeRegistry.stamp(trident, lease);
          trident.setGravity(false);
          trident.setVelocity(Vec3.ZERO);
        }
      }
      ticksLeft--;
    }

    private void pulse() {
      for (LivingRef living : StasisKit.pinned(StoppedTide.this, field, StasisKit.MAX_PINNED)) {
        if (living.isInWater() && canPVE(owner, living.location())
            && !ChronosTime.freeze(living, PULSE_TICKS + 2)) {
          living.setVelocity(Vec3.ZERO);
        }
      }
      for (Held held : tridents.values()) {
        ProjectileRef trident = held.trident();
        if (!trident.isValid() || trident.isDead()) {
          tridents.remove(trident.uuid(), held);
          TemporalFreezeRegistry.forget(trident.uuid());
        } else if (held.lease() != null && AdaptApi.scheduler().owns(trident) && field.contains(trident.location())) {
          trident.setVelocity(Vec3.ZERO);
        }
      }
    }

    private void stop() {
      if (!stopped.compareAndSet(false, true)) {
        return;
      }
      tides.remove(this);
      if (stilled) {
        TimePort.current().scaleFluids(field.center(), field.radius(), 1D, 1);
      }
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      for (Held held : tridents.values()) {
        ProjectileRef trident = held.trident();
        if (!trident.isValid() || trident.isDead()) {
          TemporalFreezeRegistry.forget(trident.uuid());
        } else if (held.lease() == null) {
          AdaptApi.scheduler().runEntity(trident, () -> ChronosTime.release(trident));
        } else {
          TemporalFreezeRegistry.release(trident, held.lease(), held.velocity());
        }
      }
      tridents.clear();
    }
  }

  /** {@code velocity} is null when the base field held the trident first, {@code lease} where its ticks are stopped. */
  private record Held(ProjectileRef trident, @Nullable Vec3 velocity, TemporalFreezeRegistry.@Nullable Lease lease) {
  }

  @ConfigDescription("A stasis field opened in water stops the water inside it for part of the field's time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the field's time the water is held at levels 1, 2 and 3.", impact = "Higher values keep the water still longer.")
    double[] heldShareByLevel = {0.5D, 0.75D, 1D};
  }
}
