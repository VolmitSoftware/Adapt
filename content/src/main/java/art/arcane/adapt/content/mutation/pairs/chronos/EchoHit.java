package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Temporal Echo replaying a thrown hit: when one of the player's flung snowballs (a thrown axe or a hurled clod)
 * lands its damage on a mob, the same mob takes a share of that damage again a moment later, if it still stands.
 */
abstract class EchoHit<C extends EchoHit.Config> extends PairAbility<C> {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final long HIT_WINDOW_MILLIS = 100L;
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  protected EchoHit(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(ChronosTemporalEcho.ID);
  }

  /** True when {@code projectile} is the kind of throw this ability echoes. */
  protected abstract boolean echoes(ProjectileRef projectile);

  /** The style the after image of the throw flies as where thrown things are real. */
  protected abstract Id ghostStyle();

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void thrown(ProjectileHitEvent e) {
    ProjectileRef projectile = e.projectile();
    if (!SNOWBALL.equals(projectile.type()) || !(projectile.shooter() instanceof PlayerRef player)
        || !(e.hitEntity() instanceof LivingRef target) || target.uuid().equals(player.uuid()) || !echoes(projectile)
        || getActiveLevel(player) <= 0 || !AuraKit.echoes(player)) {
      return;
    }
    ItemRef item = projectile.item();
    pending.put(player.uuid(), new Pending(target.uuid(), System.currentTimeMillis(),
        item == null || item.isEmpty() ? null : item.copyWithAmount(1)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (pending.isEmpty() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Pending hit = pending.get(player.uuid());
    if (hit == null || !hit.target().equals(target.uuid())) {
      return;
    }
    pending.remove(player.uuid(), hit);
    if (!e.isCancelled() && e.damage() > 0D && System.currentTimeMillis() - hit.at() <= HIT_WINDOW_MILLIS) {
      fire(player, target, target.location(), Mutations.farmed(player, target), new Echo(e.damage(), hit.item()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Echo echo = context(Echo.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (echo == null || target == null) {
      return Outcome.MISSED;
    }
    double damage = echo.damage() * byLevel(getConfig().shareByLevel, use.level());
    if (echo.item() != null && ThrownPort.current().available()) {
      AdaptApi.scheduler().runEntity(player, () -> ghost(player, target, echo.item(), damage), getConfig().delayTicks);
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !player.isOnline()) {
        return;
      }
      target.setNoDamageTicks(0);
      target.damage(damage, player);
      cue(target.location().add(0D, 1D, 0D), FxCue.of(ChronosCues.ECHO), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> cueFx
          .particle(Particles.ENCHANT, 8, 0.3D, 0.5D, 0.3D, 0.2D, 0.02D));
    }, getConfig().delayTicks);
    return Outcome.INSTANT;
  }

  /**
   * The echo where thrown things are real: an after image of the throw leaves the player's hand and flies straight at
   * the mob, and the echo damage lands when it strikes, or as it arrives if the mob stepped aside.
   */
  private void ghost(PlayerRef player, LivingRef target, ItemRef item, double damage) {
    if (!player.isOnline() || !target.isValid() || target.isDead() || !target.location().sameWorld(player.location())) {
      return;
    }
    Loc from = player.eyeLocation();
    Vec3 toward = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(from.position());
    double distance = Math.sqrt(toward.lengthSquared());
    if (distance < 1.0E-3D) {
      return;
    }
    double speed = 1.2D;
    AtomicBoolean struck = new AtomicBoolean();
    Runnable strike = () -> AdaptApi.scheduler().runEntity(target, () -> {
      if (struck.compareAndSet(false, true) && target.isValid() && !target.isDead() && player.isOnline()) {
        target.setNoDamageTicks(0);
        target.damage(damage, player);
        cue(target.location().add(0D, 1D, 0D), FxCue.of(ChronosCues.ECHO), FxPriority.COMBAT, FxKind.AESTHETIC,
            player, (FxEmitter cueFx) -> cueFx.particle(Particles.ENCHANT, 8, 0.3D, 0.5D, 0.3D, 0.2D, 0.02D));
      }
    });
    int travel = (int) Math.ceil(distance / speed) + 2;
    Optional<Thrown> thrown = ThrownPort.current().throwItem(player, item, from, toward.normalize().multiply(speed),
        ThrownSpec.builder(ghostStyle()).gravity(0D).drag(0D).spin(24D).lifetimeTicks(travel + 4)
            .onHit((ThrownHit hit) -> {
              hit.thrown().remove();
              strike.run();
            }).build());
    if (thrown.isEmpty()) {
      strike.run();
      return;
    }
    ChronosFidelity.accent(this, from, ChronosCues.ECHO, ChronosCues.path(from, target.location()), player);
    AdaptApi.scheduler().runEntity(player, strike, travel);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void leave(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  private record Pending(UUID target, long at, @Nullable ItemRef item) {
  }

  private record Echo(double damage, @Nullable ItemRef item) {
  }

  /** What every throw echo tunes. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the throw's damage the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks between the throw's hit and its echo.", impact = "Higher values give the mob longer to escape.")
    int delayTicks = 20;
  }
}
