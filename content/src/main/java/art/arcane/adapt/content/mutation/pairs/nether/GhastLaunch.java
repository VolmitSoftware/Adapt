package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Kinetics, second ability: blasts Ghast Ward softens throw you as a controlled launch along your look
 * instead of knocking you about, and the fall that follows does not hurt.
 */
public final class GhastLaunch extends PairAbility<GhastLaunch.Config> {
  private final Map<UUID, Double> softFalls = new ConcurrentHashMap<>();

  public GhastLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().launchBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().safeFallByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    if (e.cause() == DamageCause.FALL) {
      Double safe = softFalls.remove(player.uuid());
      if (safe != null && player.fallDistance() <= safe) {
        e.setCancelled(true);
      }
      return;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    if (!e.isCancelled() && (fireball || NetherBlastWard.isExplosion(e.cause())) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!softFalls.isEmpty() && e.player().isOnGround() && e.player().fallDistance() <= 0F) {
      softFalls.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    softFalls.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void leap(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (player.isSneaking() && !player.isFlying() && player.vehicle() == null
        && Id.minecraft("mace").equals(player.inventory().mainHand().type()) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 launch = player.location().direction().normalize().multiply(byLevel(getConfig().launchBlocksByLevel, use.level())
        * getConfig().speedPerBlock).add(0D, getConfig().lift, 0D);
    softFalls.put(player.uuid(), byLevel(getConfig().safeFallByLevel, use.level()));
    if (PredictedMotion.available()) {
      PredictedMotion.arm(player, NetherDeclarations.Kernels.GHAST_LAUNCH, new MotionTuning(use.level(), Map.of(
          "speed", byLevel(getConfig().launchBlocksByLevel, use.level()) * getConfig().speedPerBlock,
          "lift", getConfig().lift)));
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(player, () -> player.setVelocity(launch), 1);
    fx(player.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).burst(Particles.CLOUD, 10, 0.5D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crouch and jump with your mace to launch along your aim. Blasts can launch you too. Your next landing is cushioned.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rough launch distance in blocks, at levels 1, 2 and 3.", impact = "Higher values throw you further.")
    double[] launchBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Launch speed per block of distance.", impact = "Higher values launch harder for the same distance.")
    double speedPerBlock = 0.18D;
    @ConfigDoc(value = "Upward speed the launch adds.", impact = "Higher values arc the launch higher.")
    double lift = 0.35D;
    @ConfigDoc(value = "Longest fall after a launch that does no damage, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover bigger drops.")
    double[] safeFallByLevel = {10D, 15D, 20D};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
