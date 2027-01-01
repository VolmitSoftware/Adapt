package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftRemoteContainers;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Seaborne, second ability: right-click with a Reliquary Portkey, bound or not, to open the sunken chest
 * or barrel you look at through the water, up to the level's reach, as a remote view. Nothing is bound or spent.
 */
public final class SalvagePortkey extends PairAbility<SalvagePortkey.Config> {
  private static final Id CUE = Id.adapt("rift/salvage_portkey");

  private static final Id WATER = Id.minecraft("water");
  private static final Id BARREL = Id.minecraft("barrel");
  private static final Id BARREL_OPEN = Id.minecraft("block.barrel.open");
  private static final Id CHEST_OPEN = Id.minecraft("block.chest.open");
  private static final int AIM_TICKS = 6;
  private final Map<UUID, Long> aimed = new ConcurrentHashMap<>();
  private static final Set<Id> SUNKEN = Set.of(Id.minecraft("chest"), Id.minecraft("trapped_chest"), Id.minecraft("barrel"));
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private static final double STEP = 0.25D;
  private static final int HARD_MAX_REACH = 128;

  private final RiftRemoteContainers access = new RiftRemoteContainers(this, (PlayerRef player) -> {
  }, (PlayerRef player) -> {
  });

  public SalvagePortkey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(level), 0), 1);
  }

  @Override
  public void unregister() {
    super.unregister();
    access.shutdown();
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND
        || e.useItem() == UseResult.DENY || !BoundEnderPearl.isBindableItem(player.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    BlockRef target = sunkenTarget(player, reach(level));
    if (target == null || !access.canOpen(player, ProtectionProbes.containerBlocks(target, true), target.location())) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    fire(player, null, target.location(), false, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef target = context(BlockRef.class);
    PlayerRef player = use.player();
    if (target == null || !BoundEnderPearl.isBindableItem(player.inventory().mainHand())) {
      return Outcome.MISSED;
    }
    access.open(player, target.location(), (PlayerRef viewer) -> getActiveLevel(viewer) > 0);
    RiftFidelity.tether(player, "salvage-open", RiftFidelity.hand(player), target.location().add(0.5D, 0.5D, 0.5D), 30);
    RiftFidelity.outlineBlock(player, "salvage-aim", target.location(), RiftFidelity.TEAR, 40);
    Loc centre = target.location().add(0.5D, 0.5D, 0.5D);
    Id open = openSound(target.type());
    Fx.now(this, player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player).sound(open, 0.5F, 0.8F);
    Fx.now(this, centre, FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).except(player).sound(open, 0.5F, 0.8F);
    cue(centre, new FxCue(CUE, FxArgs.builder().id("block", target.type()).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
          cueFx.particle(Particles.BUBBLE, 10, 0D, 0.6D, 0D, 0.3D, 0.05D);
          RiftCues.ringRig(this, centre, player, 1.1D, 0.3D);
        });
    return Outcome.INSTANT;
  }

  /** While a Portkey is held, the sunken container the look would open stays outlined through the water. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!MarkPort.current().renders(player)
        || !BoundEnderPearl.isBindableItem(player.inventory().mainHand())) {
      return;
    }
    long tick = AdaptApi.platform().host().currentTick();
    Long last = aimed.get(player.uuid());
    if (last != null && tick - last < AIM_TICKS) {
      return;
    }
    aimed.put(player.uuid(), tick);
    int level = getActiveLevel(player);
    BlockRef target = level <= 0 ? null : sunkenTarget(player, reach(level));
    if (target != null) {
      RiftFidelity.outlineBlock(player, "salvage-aim", target.location(), RiftFidelity.TEAR, AIM_TICKS + 2);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    aimed.remove(e.player().uuid());
    access.playerLeft(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    access.viewClosed(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    access.blockChanged(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    access.blockChanged(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      access.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    for (BlockRef block : e.blocks()) {
      access.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    for (BlockRef block : e.blocks()) {
      access.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityChangeBlockEvent e) {
    access.blockChanged(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      access.chunkUnloaded(e.world(), e.chunk().x(), e.chunk().z());
    }
  }

  /**
   * The first block past air and water along the player's look, when it is a chest or barrel touching water and the
   * look crossed water to reach it; a shoreline chest seen through open air is not sunken.
   */
  private static @Nullable BlockRef sunkenTarget(PlayerRef player, double reach) {
    Loc eye = player.eyeLocation();
    Vec3 step = eye.direction().normalize().multiply(STEP);
    Loc at = eye;
    int lastX = Integer.MIN_VALUE;
    int lastY = Integer.MIN_VALUE;
    int lastZ = Integer.MIN_VALUE;
    boolean crossedWater = false;
    for (double travelled = 0D; travelled <= reach; travelled += STEP) {
      at = at.add(step);
      if (at.blockX() == lastX && at.blockY() == lastY && at.blockZ() == lastZ) {
        continue;
      }
      lastX = at.blockX();
      lastY = at.blockY();
      lastZ = at.blockZ();
      if (!at.world().isChunkLoaded(lastX >> 4, lastZ >> 4) || !AdaptApi.scheduler().owns(at)) {
        return null;
      }
      BlockRef block = at.world().blockAt(at);
      if (block.isAir() || block.isLiquid() || (block.isPassable() && !block.isSolid())) {
        crossedWater |= WATER.equals(block.type());
        continue;
      }
      return crossedWater && SUNKEN.contains(block.type()) && touchesWater(block) && block.container() != null ? block : null;
    }
    return null;
  }

  /** The vanilla open sound of a sunken container: a barrel's own, else a chest's. */
  static Id openSound(Id container) {
    return BARREL.equals(container) ? BARREL_OPEN : CHEST_OPEN;
  }

  private static boolean touchesWater(BlockRef block) {
    for (BlockFace face : FACES) {
      if (block.relative(face).type().equals(WATER)) {
        return true;
      }
    }
    return false;
  }

  private double reach(int level) {
    return Math.min(HARD_MAX_REACH, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("A Reliquary Portkey opens sunken chests and barrels from afar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a sunken container can be opened from at levels 1, 2 and 3, in blocks; never above 128.", impact = "Higher values open deeper wrecks from the surface.")
    double[] reachByLevel = {32D, 64D, 128D};
  }
}
