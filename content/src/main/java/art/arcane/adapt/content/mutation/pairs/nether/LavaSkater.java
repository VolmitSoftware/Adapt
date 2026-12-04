package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Kinetics, first ability: Lava Walker carries your sprint, so you skate across lava near sprint speed,
 * and jumping off lava bounces you up as Rubber Soul does.
 */
public final class LavaSkater extends PairAbility<LavaSkater.Config> {
  private static final double SPRINT_SPEED = 0.28D;
  private static final int SKATE_TICKS = 20;
  private final Map<UUID, Skate> skating = new ConcurrentHashMap<>();

  public LavaSkater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(Hellwalker.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().sprintShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().bounceBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (PredictedMotion.available()) {
      int level = getActiveLevel(player);
      PredictedMotion.sync(player, NetherDeclarations.Kernels.LAVA_SKATE, level <= 0 ? null : new MotionTuning(level,
          Map.of("speed", SPRINT_SPEED * byLevel(getConfig().sprintShareByLevel, level), "carve", getConfig().carve,
              "jumpLift", bounce(byLevel(getConfig().bounceBlocksByLevel, level)))));
      return;
    }
    if (!e.changedPosition() || !player.isSprinting() || getActiveLevel(player) <= 0 || !NetherKit.striding(player)) {
      return;
    }
    Skate skate = skating.get(player.uuid());
    if (skate != null && skate.until() >= System.currentTimeMillis()) {
      skate(player, skate.share());
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    skating.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (!PredictedMotion.available() && getActiveLevel(player) > 0 && NetherKit.striding(player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(PlayerJumpEvent.class) != null) {
      double blocks = byLevel(getConfig().bounceBlocksByLevel, use.level());
      player.setVelocity(player.velocity().withY(bounce(blocks)));
      player.setFallDistance(0F);
      fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).burst(Particles.LAVA, 4, 0.4D);
      return Outcome.INSTANT;
    }
    double share = byLevel(getConfig().sprintShareByLevel, use.level());
    if (!skate(player, share)) {
      return Outcome.MISSED;
    }
    skating.put(player.uuid(), new Skate(share, System.currentTimeMillis() + (SKATE_TICKS * 50L)));
    return Outcome.lasting(player, SKATE_TICKS);
  }

  private static boolean skate(PlayerRef player, double share) {
    Vec3 ahead = player.location().direction().withY(0D);
    if (ahead.lengthSquared() <= 1.0E-6D) {
      return false;
    }
    Vec3 glide = ahead.normalize().multiply(SPRINT_SPEED * share);
    player.setVelocity(new Vec3(glide.x(), Math.max(0D, player.velocity().y()), glide.z()));
    return true;
  }

  private record Skate(double share, long until) {
  }

  /** Upward speed that lifts a player about {@code blocks} high under normal gravity. */
  static double bounce(double blocks) {
    return Math.sqrt(2D * 0.08D * Math.max(0D, blocks)) + 0.1D;
  }

  @ConfigDescription("Sprinting across lava skates you along, and jumping off lava bounces you up.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{1000L, 1000L, 1000L};
    }

    @ConfigDoc(value = "Skating speed as a share of sprint speed, at levels 1, 2 and 3.", impact = "Higher values cross lava faster.")
    double[] sprintShareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Height of a bounce off lava in blocks, at levels 1, 2 and 3.", impact = "Higher values bounce higher.")
    double[] bounceBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of the turn toward the look a predicted skater makes each tick, from 0 to 1.", impact = "Higher values carve tighter turns.")
    double carve = 0.3D;
  }
}
