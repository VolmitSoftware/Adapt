package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftPearlBounce;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * Rift leading Pickaxe, first ability: a pearl landing on stone bores a plug into it, the stone goes to your
 * inventory and you arrive inside.
 */
public final class BurrowingPearl extends PairAbility<BurrowingPearl.Config> {
  private static final Id CUE = Id.adapt("rift/burrowing_pearl");

  private static final Id AIR = Id.minecraft("air");
  private static final Id STAND_IN_PICKAXE = Id.minecraft("stone_pickaxe");

  public BurrowingPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    RiftPearlBounce.onLanding(getId(), this::boltLanded);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, size(level, 0) + " x " + size(level, 1) + " x " + size(level, 2), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = RiftPearlRicochets.pearlThrower(e);
    if (e.isCancelled() || player == null || getActiveLevel(player) <= 0 || !PickaxeBore.STONE.contains(e.hitBlock().type())) {
      return;
    }
    fire(player, null, e.hitBlock().location(), Mutations.farmed(e.hitBlock()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef hit = e.hitBlock();
    BlockFace face = e.hitFace();
    Plug plug = plug(hit, face, use.level());
    if (!roomy(player, plug)) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    Loc arrival = plug.feet().location().add(0.5D, 0D, 0.5D).withRotation(origin.yaw(), origin.pitch());
    if (!SafeTeleport.allowsFixed(this, player, arrival)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    e.projectile().remove();
    if (BreakWavePort.current().available() && wave(player, plug, width(use.level()),
        () -> AdaptApi.scheduler().runEntity(player, () -> arrive(player, arrival)))) {
      return Outcome.INSTANT;
    }
    ItemRef tool = tool(player);
    for (BlockRef cell : plug.cells()) {
      bore(player, cell, tool);
    }
    arrive(player, arrival);
    return Outcome.INSTANT;
  }

  private void arrive(PlayerRef player, Loc arrival) {
    if (SafeTeleport.ready(this, player, arrival)) {
      player.teleport(arrival, TeleportCause.ENDER_PEARL);
    }
  }

  /**
   * A Pearl Rebound bolt landing on stone: the bolt cannot wait for a staged bore before its teleport, so the plug
   * opens at once and the stone flies to the player as they arrive inside it.
   */
  private @Nullable Loc boltLanded(PlayerRef player, BoltHit hit, Loc destination) {
    BlockRef block = hit.block();
    int level = getActiveLevel(player);
    if (block == null || level <= 0 || !PickaxeBore.STONE.contains(block.type()) || Mutations.farmed(block)
        || !canInteract(player, block.location())) {
      return null;
    }
    Plug plug = plug(block, face(hit.velocity()), level);
    Loc arrival = plug.feet().location().add(0.5D, 0D, 0.5D);
    if (!roomy(player, plug) || !SafeTeleport.allowsFixed(this, player, arrival)) {
      return null;
    }
    ItemRef tool = tool(player);
    for (BlockRef cell : plug.cells()) {
      bore(player, cell, tool);
    }
    return SafeTeleport.ready(this, player, arrival) ? arrival : null;
  }

  private boolean roomy(PlayerRef player, Plug plug) {
    for (BlockRef room : plug.room()) {
      if (!readable(room) || room.isLiquid() || (!room.isPassable() && !boreable(player, room))
          || room.type().equals(Id.minecraft("fire")) || room.type().equals(Id.minecraft("soul_fire"))) {
        return false;
      }
    }
    return true;
  }

  /** The plug breaks one depth layer a tick with staged cracking, then the player arrives inside it. */
  private boolean wave(PlayerRef player, Plug plug, int perLayer, Runnable arrive) {
    ItemRef tool = tool(player);
    List<BlockRef> cells = new ArrayList<>();
    for (BlockRef cell : plug.cells()) {
      if (boreable(player, cell)) {
        cells.add(cell);
      }
    }
    if (cells.isEmpty()) {
      return false;
    }
    return BreakWavePort.current().start(player, cells, new BreakWaveSpec(Math.max(1, perLayer), 2,
        (BlockRef cell) -> bore(player, cell, tool), arrive));
  }

  private void bore(PlayerRef player, BlockRef cell, ItemRef tool) {
    if (!boreable(player, cell)) {
      return;
    }
    List<ItemRef> drops = Mutations.farmed(cell) ? List.of() : cell.drops(tool, player);
    cue(cell.center(), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.blockCrack(cell.state()), 3, 0, 0, 0, 0.2D, 0D));
    Loc from = cell.center();
    cell.setType(AIR, true);
    for (ItemRef drop : drops) {
      RiftFidelity.toPlayer(this, player, drop, from);
      for (ItemRef leftover : player.inventory().addItem(drop)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
  }

  private static BlockFace face(Vec3 velocity) {
    double ax = Math.abs(velocity.x());
    double ay = Math.abs(velocity.y());
    double az = Math.abs(velocity.z());
    if (ay >= ax && ay >= az) {
      return velocity.y() > 0D ? BlockFace.DOWN : BlockFace.UP;
    }
    if (ax >= az) {
      return velocity.x() > 0D ? BlockFace.WEST : BlockFace.EAST;
    }
    return velocity.z() > 0D ? BlockFace.NORTH : BlockFace.SOUTH;
  }

  private int width(int level) {
    return size(level, 0) * size(level, 2);
  }

  private static boolean readable(BlockRef block) {
    return block.y() >= block.world().minHeight() && block.y() < block.world().maxHeight()
        && AdaptApi.scheduler().owns(block.location()) && block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4)
        && block.world().isInsideBorder(block.center().position());
  }

  private boolean boreable(PlayerRef player, BlockRef block) {
    return readable(block) && PickaxeBore.STONE.contains(block.type()) && canBlockBreak(player, block.location());
  }

  private static ItemRef tool(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    return ItemKinds.isPickaxe(hand) ? hand : AdaptApi.platform().host().items().create(STAND_IN_PICKAXE, 1);
  }

  /**
   * The blocks bored behind the struck face: across a wall {@code width} wide and {@code height} tall reaching
   * {@code depth} in, or into a floor or ceiling {@code width} by {@code depth} and {@code height} deep.
   */
  private Plug plug(BlockRef hit, BlockFace face, int level) {
    int width = size(level, 0);
    int depth = size(level, 1);
    int height = size(level, 2);
    List<BlockRef> cells = new ArrayList<>();
    BlockRef feet;
    if (face.dy() == 0) {
      int inX = -face.dx();
      int inZ = -face.dz();
      for (int d = 0; d < depth; d++) {
        for (int h = 0; h < height; h++) {
          for (int w = 0; w < width; w++) {
            int across = w - ((width - 1) / 2);
            cells.add(hit.relative((d * inX) + (across * inZ), h, (d * inZ) + (across * inX)));
          }
        }
      }
      feet = hit;
    } else {
      int down = face.dy() > 0 ? -1 : 1;
      for (int h = 0; h < height; h++) {
        for (int x = 0; x < width; x++) {
          for (int z = 0; z < depth; z++) {
            cells.add(hit.relative(x - ((width - 1) / 2), h * down, z - ((depth - 1) / 2)));
          }
        }
      }
      feet = down < 0 ? hit.relative(0, 1 - height, 0) : hit;
    }
    return new Plug(cells, feet, List.of(feet, feet.relative(BlockFace.UP)));
  }

  private int size(int level, int axis) {
    return Math.max(1, byLevel(switch (axis) {
      case 0 -> getConfig().widthByLevel;
      case 1 -> getConfig().depthByLevel;
      default -> getConfig().heightByLevel;
    }, level));
  }

  private record Plug(List<BlockRef> cells, BlockRef feet, List<BlockRef> room) {
  }

  @ConfigDescription("Pearl into stone to cut a room and collect its drops. The bore checks claims before digging and rechecks the opening before you arrive.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Plug width across the struck face, in blocks, at levels 1, 2 and 3.", impact = "Higher values bore wider plugs.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Plug depth into a wall, or second floor dimension, in blocks, at levels 1, 2 and 3.", impact = "Higher values bore deeper plugs.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Plug height on a wall, or depth into a floor or ceiling, in blocks, at levels 1, 2 and 3; at least 2 leaves room to stand.", impact = "Higher values bore taller plugs.")
    int[] heightByLevel = {2, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 8000L, 5000L};
    }
  }
}
