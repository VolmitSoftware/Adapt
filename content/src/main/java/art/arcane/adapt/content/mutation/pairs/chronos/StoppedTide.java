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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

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
  private static final Id WATER = Id.minecraft("water");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final int PULSE_TICKS = 2;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this);
  private final Set<Tide> tides = ConcurrentHashMap.newKeySet();

  public StoppedTide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().heldShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void landing(ProjectileHitEvent e) {
    fields.landing(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(ProjectileHitEvent e) {
    StasisKit.Field field = fields.landed(e);
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner != null && inWater(field.center())) {
      fire(owner, null, field.center(), false, field);
    }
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
    tide.task = AdaptApi.scheduler().repeatAt(field.center(), tide::pulse, 0L, PULSE_TICKS);
    field.onEnd(tide::stop);
    fx(field.center(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .ring(Particles.BUBBLE, field.radius(), 16, 0.05D);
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
    private volatile TaskHandle task;
    private int ticksLeft;

    private Tide(StasisKit.Field field, PlayerRef owner, int ticks) {
      this.field = field;
      this.owner = owner;
      this.ticksLeft = ticks;
    }

    private void pulse() {
      if (field.ended() || ticksLeft <= 0) {
        stop();
        return;
      }
      ticksLeft -= PULSE_TICKS;
      for (LivingRef living : StasisKit.pinned(StoppedTide.this, field, StasisKit.MAX_PINNED)) {
        if (living.isInWater() && canPVE(owner, living.location())) {
          living.setVelocity(Vec3.ZERO);
        }
      }
      for (ProjectileRef trident : StasisKit.projectiles(field, StasisKit.MAX_PINNED,
          (ProjectileRef projectile) -> projectile.type().equals(TRIDENT))) {
        tridents.computeIfAbsent(trident.uuid(), (UUID unused) -> new Held(trident, trident.velocity(),
            trident.hasGravity()));
        trident.setGravity(false);
        trident.setVelocity(Vec3.ZERO);
      }
    }

    private void stop() {
      if (!stopped.compareAndSet(false, true)) {
        return;
      }
      tides.remove(this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      for (Held held : tridents.values()) {
        if (held.trident().isValid() && !held.trident().isDead()) {
          held.trident().setGravity(held.gravity());
          held.trident().setVelocity(held.velocity());
        }
      }
      tridents.clear();
    }
  }

  private record Held(ProjectileRef trident, Vec3 velocity, boolean gravity) {
  }

  @ConfigDescription("A stasis field opened in water stops the water inside it for part of the field's time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the field's time the water is held at levels 1, 2 and 3.", impact = "Higher values keep the water still longer.")
    double[] heldShareByLevel = {0.5D, 0.75D, 1D};
  }
}
