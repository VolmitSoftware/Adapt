package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Excavation leading Golemancy, second ability: Earth Mover throws the mobs it launches toward your nearest Guardian
 * golem, which strikes each one as it lands.
 */
public final class PitchToTheGuard extends PairAbility<PitchToTheGuard.Config> {
  private Subscription waveHook = Subscription.NONE;

  private final Launches launches = new Launches();

  public PitchToTheGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().strikeByLevel, level), 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    waveHook = launches.follow(this);
  }

  @Override
  public void unregister() {
    waveHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    GolemHandle guardian = Golems.nearest(player, GolemCoreType.GUARDIAN, byLevel(getConfig().radiusByLevel, use.level()));
    if (guardian == null) {
      return Outcome.MISSED;
    }
    MobRef golem = guardian.entity();
    double multiplier = byLevel(getConfig().strikeByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> {
      Vec3 toward = golem.location().position().subtract(target.location().position()).withY(0D);
      if (toward.lengthSquared() > 0.01D) {
        double speed = Math.min(getConfig().maxThrowSpeed, Math.sqrt(toward.length()) * 0.25D);
        target.setVelocity(toward.normalize().multiply(speed).withY(getConfig().lift));
      }
    }, 1L);
    if (ExcavationFidelity.landings()) {
      strikeOnLanding(player, golem, target, multiplier);
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(target, () -> strike(golem, target, multiplier), getConfig().strikeTicks);
    return Outcome.INSTANT;
  }

  private void strike(MobRef golem, LivingRef target, double multiplier) {
    if (target.isValid() && !target.isDead() && golem.isValid()
        && target.location().distance(golem.location()) <= getConfig().strikeReach) {
      double attack = golem.hasAttribute(Attributes.ATTACK_DAMAGE) ? golem.attributeValue(Attributes.ATTACK_DAMAGE) : 7D;
      golem.setTarget(target);
      AbilityDamage.deal(target, attack * multiplier, golem);
    }
  }

  /** Watches the thrown mob each tick and swings the golem on the tick it touches down. */
  private void strikeOnLanding(PlayerRef player, MobRef golem, LivingRef target, double multiplier) {
    AtomicBoolean airborne = new AtomicBoolean(false);
    AtomicInteger ticks = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      int age = ticks.incrementAndGet();
      boolean grounded = target.isOnGround();
      if (!grounded) {
        airborne.set(true);
      }
      boolean landed = airborne.get() && grounded;
      if (!landed && age < getConfig().strikeTicks * 3 && target.isValid() && !target.isDead()) {
        return;
      }
      TaskHandle handle = task.get();
      if (handle != null) {
        handle.cancel();
      }
      if (landed && golem.isValid()) {
        golem.swingHand(Hand.MAIN_HAND);
        ExcavationFidelity.cue(this, target, "clod_impact", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter ignored) -> {
            });
        strike(golem, target, multiplier);
      }
    }, 2L, 1L, () -> {
    }));
  }

  @ConfigDescription("Earth Mover throws mobs toward your Guardian golem, which strikes them as they land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to your Guardian golem it must be within at levels 1, 2 and 3.", impact = "Higher values pitch to golems farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Golem strike as a multiple of its attack at levels 1, 2 and 3.", impact = "Higher values make the catch hit harder.")
    double[] strikeByLevel = {1.2D, 1.4D, 1.6D};
    @ConfigDoc(value = "Fastest throw toward the golem.", impact = "Higher values carry mobs farther.")
    double maxThrowSpeed = 1.2D;
    @ConfigDoc(value = "Upward speed of the throw.", impact = "Higher values loft mobs higher.")
    double lift = 0.4D;
    @ConfigDoc(value = "Ticks after the throw the golem strikes, about when the mob lands.", impact = "Raise it for longer throws.")
    int strikeTicks = 20;
    @ConfigDoc(value = "Blocks from the golem a landed mob must be for the strike.", impact = "Higher values forgive short throws.")
    double strikeReach = 4D;
  }
}
