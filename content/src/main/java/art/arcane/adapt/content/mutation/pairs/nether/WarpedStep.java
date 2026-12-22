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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

/** Nether leading Rift, second ability: warped flora you eat with Crimson Feast sends you along your look in a short blink. */
public final class WarpedStep extends FeastAbility<WarpedStep.Config> {
  static final Id WARPED_FUNGUS = Id.minecraft("warped_fungus");
  private static final Id WARPED_ROOTS = Id.minecraft("warped_roots");
  private static final double STEP = 0.5D;

  public WarpedStep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("warped_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkBlocksByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!WARPED_FUNGUS.equals(eaten()) && !WARPED_ROOTS.equals(eaten())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc from = player.location();
    Loc to = landing(from, byLevel(getConfig().blinkBlocksByLevel, use.level()));
    if (to == null) {
      return Outcome.MISSED;
    }
    Loc admitted = RiftBlink.admitPredicted(this, player, from, to);
    if (admitted == null || admitted.distanceSquared(to) > 1.0E-6D
        || !RiftBlinkPath.isSafeDestination(admitted, player.height())) {
      return Outcome.MISSED;
    }
    if (PredictedMotion.available()) {
      Vec3 path = admitted.position().subtract(from.position());
      PredictedMotion.arm(player, NetherDeclarations.Kernels.WARPED_STEP, new MotionTuning(use.level(), Map.of(
          "distance", path.length(), "ticks", 3D, "flat", 1D, "aimX", path.x(), "aimZ", path.z())));
      return Outcome.INSTANT;
    }
    CompletableFuture<Boolean> moved = player.teleport(admitted, TeleportCause.PLUGIN);
    if (moved.isDone() && (moved.isCompletedExceptionally() || !Boolean.TRUE.equals(moved.getNow(false)))) {
      return Outcome.MISSED;
    }
    fx(from.add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player).burst(Particles.PORTAL, 16, 0.5D);
    fx(to.add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.REVERSE_PORTAL, 16, 0.5D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.3F);
    return Outcome.INSTANT;
  }

  /** The furthest spot along the look, up to {@code blocks} away, where the player stands clear of walls and lava. */
  static @Nullable Loc landing(Loc from, double blocks) {
    WorldRef world = from.world();
    Vec3 dir = from.direction().withY(0D);
    if (world == null || !Double.isFinite(blocks) || dir.lengthSquared() <= 1.0E-6D) {
      return null;
    }
    dir = dir.normalize();
    Loc best = null;
    for (double d = STEP; d <= blocks; d += STEP) {
      Loc at = from.add(dir.x() * d, 0D, dir.z() * d);
      if (!RiftBlinkPath.isSafeDestination(at, 1.8D)) {
        break;
      }
      BlockRef feet = world.blockAt(at);
      if (!feet.isPassable() || !feet.relative(0, 1, 0).isPassable()) {
        break;
      }
      if (!feet.isLiquid() && feet.relative(0, -1, 0).isSolid()) {
        best = at;
      }
    }
    return best;
  }

  @ConfigDescription("Eat warped roots or warped fungus with Crimson Feast to blink toward the farthest clear landing ahead. Sneak to use it even when full.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest blink in blocks, at levels 1, 2 and 3.", impact = "Higher values blink further.")
    double[] blinkBlocksByLevel = {8D, 12D, 16D};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 5_000L, 3_000L};
    }
  }
}
