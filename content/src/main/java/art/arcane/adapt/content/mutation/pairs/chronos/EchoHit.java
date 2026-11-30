package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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
  }

  /** True when {@code projectile} is the kind of throw this ability echoes. */
  protected abstract boolean echoes(ProjectileRef projectile);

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
    pending.put(player.uuid(), new Pending(target.uuid(), System.currentTimeMillis()));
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
      fire(player, target, target.location(), Mutations.farmed(player, target), new Echo(e.damage()));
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
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !player.isOnline()) {
        return;
      }
      target.setNoDamageTicks(0);
      target.damage(damage, player);
      fx(target.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.ENCHANT, 8, 0.3D, 0.5D, 0.3D, 0.2D, 0.02D);
    }, getConfig().delayTicks);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void leave(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  private record Pending(UUID target, long at) {
  }

  private record Echo(double damage) {
  }

  /** What every throw echo tunes. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the throw's damage the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks between the throw's hit and its echo.", impact = "Higher values give the mob longer to escape.")
    int delayTicks = 20;
  }
}
