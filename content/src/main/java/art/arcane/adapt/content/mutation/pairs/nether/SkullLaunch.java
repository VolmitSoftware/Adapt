package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/**
 * Nether leading Agility, second ability: a wither skull thrown at the ground while you are in the air bursts under
 * you and throws you along your look like an Air Dash.
 */
public final class SkullLaunch extends PairAbility<SkullLaunch.Config> {
  public SkullLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_rocket"));
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> {
      if (!player.isOnGround() && player.location().pitch() >= getConfig().minimumPitch && getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false, skull);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().launchBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null || player.isOnGround() || player.location().pitch() < getConfig().minimumPitch
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Thrown real = context(Thrown.class);
    if (real != null) {
      real.remove();
      double blocks = byLevel(getConfig().launchBlocksByLevel, use.level());
      if (PredictedMotion.available()) {
        PredictedMotion.arm(player, NetherDeclarations.Kernels.SKULL_LAUNCH, new MotionTuning(use.level(), Map.of(
            "speed", blocks * 0.18D, "lift", getConfig().lift, "flat", 1D)));
      } else {
        player.setVelocity(launch(player.location().yaw(), blocks, getConfig().lift));
      }
      player.setFallDistance(0F);
      return Outcome.INSTANT;
    }
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef skull = e.projectile();
    e.setCancelled(true);
    skull.remove();
    player.setVelocity(launch(player.location().yaw(), byLevel(getConfig().launchBlocksByLevel, use.level()),
        getConfig().lift));
    player.setFallDistance(0F);
    fx(player.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player)
        .burst(Particles.SOUL, 14, 0.6D)
        .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
        .sound(Sounds.ENTITY_WITHER_SHOOT, 0.7F, 1.3F);
    return Outcome.INSTANT;
  }

  /** The launch velocity along {@code yaw} that carries about {@code blocks} blocks. */
  static Vec3 launch(float yaw, double blocks, double lift) {
    Vec3 flat = Vec3.fromRotation(yaw, 0F).withY(0D).normalize();
    return flat.multiply(blocks * 0.18D).withY(lift);
  }

  @ConfigDescription("A skull thrown at the ground mid-air bursts under you and launches you along your look.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rough launch distance in blocks, at levels 1, 2 and 3.", impact = "Higher values launch you further.")
    double[] launchBlocksByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Upward speed the launch adds.", impact = "Higher values arc the launch higher.")
    double lift = 0.45D;
    @ConfigDoc(value = "How far down you must look, in degrees, for the throw to count as at the ground.", impact = "Lower values launch on flatter throws.")
    float minimumPitch = 45F;

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 20_000L, 15_000L};
    }
  }
}
