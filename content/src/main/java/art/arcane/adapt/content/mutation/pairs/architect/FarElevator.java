package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Rift, first ability: your two newest Elevators that do not share a column link, however far apart
 * in one world, and sneaking on one blinks you to the other, keeping your facing.
 */
public final class FarElevator extends PairAbility<FarElevator.Config> {
  private static final Vec3 FLAT = new Vec3(0D, 0.05D, 0D);
  private static final Quat FLAT_CARD = ArchitectPlain.cardFacing(Vec3.UP);
  private final PlacedBlocks elevators = new PlacedBlocks(2);

  public FarElevator(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().distanceByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (Elevators.isElevatorItem(e.itemInHand()) && getActiveLevel(e.player()) > 0) {
      elevators.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      descend(e.player());
    }
  }

  private void descend(PlayerRef player) {
    if (elevators.isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef from = Elevators.under(elevators, player.world().blockAt(player.location()), player.uuid());
    if (from != null) {
      fire(player, null, from.center(), false, from);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef from = context(BlockRef.class);
    PlayerRef player = use.player();
    BlockRef to = from == null ? null : partner(player, from, byLevel(getConfig().distanceByLevel, use.level()));
    if (to == null || !to.relative(BlockFace.UP).isPassable() || !to.relative(BlockFace.UP, 2).isPassable()) {
      return Outcome.MISSED;
    }
    Loc facing = player.location();
    Loc arrive = new Loc(to.world(), to.x() + 0.5D, to.y() + 1D, to.z() + 0.5D, facing.yaw(), facing.pitch());
    if (!SafeTeleport.allowsFixed(this, player, arrive) || !RiftBlinkPath.isSafeDestination(arrive, player.height())) {
      return Outcome.MISSED;
    }
    Loc leave = top(from, facing.yaw());
    Loc land = top(to, facing.yaw());
    cue(leave, FxCue.of(ArchitectDeclarations.Cues.ELEVATOR_TEAR), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> ArchitectPlain.flat(fallback, Particles.PORTAL, 10, FLAT, Vec3.UP, 0.05D, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.2F));
    ArchitectPlain.packCard(this, leave.add(0D, 0.02D, 0D), player, PackLook.RIFT_TEAR, SkillMaterial.RIFT_VIOLET, 0.9D, FLAT_CARD, 12);
    player.teleport(arrive, TeleportCause.PLUGIN);
    cue(land, new FxCue(ArchitectDeclarations.Cues.ELEVATOR_TEAR, FxArgs.builder().flag("arrive", true).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> ArchitectPlain.flat(fallback, Particles.REVERSE_PORTAL, 10, FLAT, Vec3.UP, 0.05D, 0.3D)
            .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.4F, 1.4F));
    ArchitectPlain.packCard(this, land.add(0D, 0.02D, 0D), player, PackLook.RIFT_TEAR, SkillMaterial.RIFT_VIOLET, 0.9D, FLAT_CARD, 8);
    return Outcome.INSTANT;
  }

  /** The middle of the top face of elevator {@code block}, turned to {@code yaw} so the tear runs along the heading. */
  static Loc top(BlockRef block, float yaw) {
    return new Loc(block.world(), block.x() + 0.5D, block.y() + 1D, block.z() + 0.5D, yaw, 0F);
  }

  private @Nullable BlockRef partner(PlayerRef player, BlockRef from, int distance) {
    List<BlockRef> pair = elevators.recent(player.uuid(), Long.MAX_VALUE);
    for (BlockRef other : pair) {
      if (other.equals(from) || (other.x() == from.x() && other.z() == from.z())) {
        continue;
      }
      if (other.world().equals(from.world()) && other.center().distanceSquared(from.center()) <= (double) distance * distance) {
        return other;
      }
    }
    return null;
  }

  @ConfigDescription("Your two newest Elevators in different columns link as a pair you blink between.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest apart a linked pair can be at levels 1, 2 and 3, in blocks.", impact = "Higher values link elevators farther apart.")
    int[] distanceByLevel = {32, 64, 128};

    public Config() {
      cooldownMillisByLevel = new long[]{2000L, 1500L, 1000L};
    }
  }
}
