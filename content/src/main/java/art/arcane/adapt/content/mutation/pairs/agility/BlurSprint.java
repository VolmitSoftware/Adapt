package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Stealth, first ability: at Slipstream's top speed, mobs beyond a set distance cannot start targeting
 * you, and a shot you sidestep can make its shooter lose you.
 */
public final class BlurSprint extends PairAbility<BlurSprint.Config> {
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();

  public BlurSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blurBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    LivingRef current = mob.target();
    if (current != null && current.uuid().equals(player.uuid())) {
      return;
    }
    int level = getActiveLevel(player);
    double blur = byLevel(getConfig().blurBlocksByLevel, Math.max(1, level));
    if (level > 0 && AgilityMoves.atTopSpeed(player)
        && mob.location().position().distanceSquared(player.location().position()) > blur * blur) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && shot.shooter() instanceof MobRef shooter && e.entity() instanceof PlayerRef player) {
      fire(player, shooter, shooter.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef shooter) || shooter.target() == null
        || !shooter.target().uuid().equals(use.player().uuid())) {
      return Outcome.MISSED;
    }
    shooter.setTarget(null);
    fx(shooter.location(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.SMOKE, 6, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("At top run speed, far mobs cannot start targeting you, and a sidestepped shot can lose its shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance past which mobs cannot start targeting you at top speed, at levels 1, 2 and 3, in blocks.", impact = "Lower values hide you from closer mobs.")
    double[] blurBlocksByLevel = {20D, 16D, 12D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
