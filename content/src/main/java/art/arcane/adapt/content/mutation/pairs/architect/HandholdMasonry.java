package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Agility, first ability: blocks you placed recently are handholds. A Wall Jump kick off one launches
 * harder, and when Wall Jump has no kicks left, your own block still gives a few more for this airtime.
 */
public final class HandholdMasonry extends PairAbility<HandholdMasonry.Config> {
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final PlacedBlocks placed = new PlacedBlocks(256);
  private final Map<UUID, Integer> refillsUsed = playerState();

  public HandholdMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(AgilityWallJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().refillsByLevel, level), 2);
    statLore(v, Format.pc(byLevel(getConfig().launchBonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!refillsUsed.isEmpty() && e.player().isOnGround()) {
      refillsUsed.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() || player.isOnGround() || player.isFlying() || getActiveLevel(player) <= 0) {
      return;
    }
    AgilityWallJump wallJump = owned(AgilityWallJump.ID, AgilityWallJump.class);
    if (wallJump == null || Parents.level(wallJump, player) <= 0) {
      return;
    }
    BlockRef hold = handhold(player, byLevel(getConfig().windowMillisByLevel, getActiveLevel(player)));
    if (hold != null) {
      fire(player, null, hold.center(), false, hold);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef hold = context(BlockRef.class);
    if (hold == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = 1D + byLevel(getConfig().launchBonusByLevel, use.level());
    Vec3 velocity = player.velocity();
    if (velocity.y() > getConfig().kickedSpeed) {
      player.setVelocity(velocity.withY(Math.min(getConfig().maxLaunchSpeed, velocity.y() * bonus)));
    } else {
      int used = refillsUsed.getOrDefault(player.uuid(), 0);
      if (used >= byLevel(getConfig().refillsByLevel, use.level())) {
        return Outcome.MISSED;
      }
      refillsUsed.put(player.uuid(), used + 1);
      player.setVelocity(velocity.withY(Math.min(getConfig().maxLaunchSpeed, getConfig().launchSpeed * bonus)));
    }
    player.setFallDistance(0F);
    cue(hold.center(), FxCue.of(ArchitectDeclarations.Cues.GRIP_NOTCH), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .burst(Particles.blockCrack(hold.state()), 8, 0.3D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  private @Nullable BlockRef handhold(PlayerRef player, long windowMillis) {
    BlockRef feet = player.world().blockAt(player.location());
    for (BlockRef level : new BlockRef[]{feet, feet.relative(BlockFace.UP)}) {
      for (BlockFace side : SIDES) {
        BlockRef wall = level.relative(side);
        if (!wall.isAir() && placed.placedBy(wall, player.uuid(), windowMillis)) {
          return wall;
        }
      }
    }
    return null;
  }

  @ConfigDescription("Blocks you placed recently make Wall Jump kicks stronger and give extra kicks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a placed block counts as a handhold at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep older builds climbable.")
    long[] windowMillisByLevel = {30_000L, 60_000L, 120_000L};
    @ConfigDoc(value = "Extra kicks your own blocks give per airtime once Wall Jump has none left, at levels 1, 2 and 3.", impact = "Higher values climb higher walls.")
    int[] refillsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share added to each kick off your own block at levels 1, 2 and 3.", impact = "Higher values launch higher.")
    double[] launchBonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Upward speed of an extra kick before the bonus, in blocks per tick.", impact = "Higher values launch higher.")
    double launchSpeed = 0.625D;
    @ConfigDoc(value = "Upward speed above which the kick counts as Wall Jump's own and is only made stronger.", impact = "Lower values treat more motion as a Wall Jump kick.")
    double kickedSpeed = 0.3D;
    @ConfigDoc(value = "Most upward speed a kick can reach, in blocks per tick.", impact = "Lower values cap the launch.")
    double maxLaunchSpeed = 1.2D;
  }
}
