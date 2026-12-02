package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Architect, first ability: a Cartographer Pulse also draws a Chalk Line guide along the ground
 * toward the structure it finds. From level 2, a block placed on the guide lays a road along it.
 */
public final class PulseChalkLine extends PairAbility<PulseChalkLine.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final Id LINE_BLOCK = Id.minecraft("white_stained_glass");
  private static final Rgb CHALK = new Rgb(240, 240, 240);

  private final StatWatch pulses = new StatWatch();
  private final Map<UUID, Guide> guides = playerState();

  public PulseChalkLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, guideBlocks(level), 1);
    statLore(v, level >= getConfig().roadFromLevel ? getConfig().roadBlocks : 0, 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      beforePulse(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      afterPulse(e.player());
    }
  }

  private void beforePulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      pulses.before(player.uuid(), statOf(player, StatWatch.PULSES));
    }
  }

  private void afterPulse(PlayerRef player) {
    if (pulses.rose(player.uuid(), statOf(player, StatWatch.PULSES))) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    Guide guide = guides.get(player.uuid());
    int level = getActiveLevel(player);
    if (guide == null || level < getConfig().roadFromLevel || guide.until() < System.currentTimeMillis()
        || !guide.world().equals(e.block().world().uid())) {
      return;
    }
    int start = guide.indexNear(e.block().pos(), 1);
    if (start >= 0) {
      lay(player, e.block().world(), guide, start + 1, e.itemInHand().type());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    Subscription before = DiscoveryCartographerPulse.PRESSES.before(this, this::beforePulse);
    Subscription after = DiscoveryCartographerPulse.PRESSES.after(this, this::afterPulse);
    pulseHook = () -> {
      before.cancel();
      after.cancel();
    };
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.forget(e.player().uuid());
    guides.remove(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc target = PairFinds.pulseTarget(player);
    if (target == null) {
      return Outcome.MISSED;
    }
    WorldRef world = player.world();
    Loc from = player.location();
    double dx = target.x() - from.x();
    double dz = target.z() - from.z();
    double length = Math.sqrt((dx * dx) + (dz * dz));
    if (length < 1D) {
      return Outcome.MISSED;
    }
    List<BlockPos> points = new ArrayList<>();
    int blocks = (int) Math.min(length, guideBlocks(use.level()));
    for (int step = 1; step <= blocks; step++) {
      int x = (int) Math.floor(from.x() + (dx / length) * step);
      int z = (int) Math.floor(from.z() + (dz / length) * step);
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
        break;
      }
      points.add(new BlockPos(x, world.highestBlockY(x, z), z));
    }
    if (points.size() < 2) {
      return Outcome.MISSED;
    }
    guides.put(player.uuid(), new Guide(world.uid(), List.copyOf(points), System.currentTimeMillis() + getConfig().guideMillis));
    int segment = Math.max(1, getConfig().segmentBlocks);
    for (int index = 0; index < points.size() - 1; index += segment) {
      BlockPos a = points.get(index);
      BlockPos b = points.get(Math.min(points.size() - 1, index + segment));
      MarkViews.line(getId().toString(), "chalk-" + index, player,
          new Loc(world, a.x() + 0.5D, a.y() + 1.05D, a.z() + 0.5D), new Loc(world, b.x() + 0.5D, b.y() + 1.05D, b.z() + 0.5D),
          AdaptApi.platform().host().items().blockState(LINE_BLOCK), CHALK, 0.06D, (int) (getConfig().guideMillis / 50L));
    }
    return Outcome.INSTANT;
  }

  /** Lays the placed block along the guide from {@code from}, on top of the ground, paid from the player's inventory. */
  private void lay(PlayerRef player, WorldRef world, Guide guide, int from, Id type) {
    ItemRef unit = AdaptApi.platform().host().items().create(type, 1);
    if (!AdaptApi.platform().host().items().isBlock(type)) {
      return;
    }
    int laid = 0;
    for (int index = from; index < guide.points().size() && laid < getConfig().roadBlocks; index++) {
      BlockPos point = guide.points().get(index);
      BlockRef surface = world.blockAt(point.x(), point.y(), point.z());
      if (!player.inventory().containsAtLeast(unit, 1) || !surface.isSolid() || surface.blockInventory() != null
          || surface.type().equals(type) || !canBlockPlace(player, surface.location())) {
        continue;
      }
      surface.setType(type, true);
      player.inventory().removeSimilar(unit, 1);
      laid++;
    }
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int guideBlocks(int level) {
    return Math.max(2, byLevel(getConfig().guideBlocksByLevel, level));
  }

  /** The guide's ground points toward the structure and how long it stays. */
  record Guide(UUID world, List<BlockPos> points, long until) {
    int indexNear(BlockPos pos, int reach) {
      for (int index = 0; index < points.size(); index++) {
        BlockPos point = points.get(index);
        if (Math.abs(point.x() - pos.x()) <= reach && Math.abs(point.z() - pos.z()) <= reach
            && Math.abs(point.y() - pos.y()) <= reach + 1) {
          return index;
        }
      }
      return -1;
    }
  }

  @ConfigDescription("A Cartographer Pulse draws a guide along the ground toward its structure, and from level 2 lays a road on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Guide length at levels 1, 2 and 3, in blocks.", impact = "Higher values draw longer guides.")
    int[] guideBlocksByLevel = {24, 40, 64};
    @ConfigDoc(value = "The level from which a block placed on the guide lays a road.", impact = "Lower values give the road sooner.")
    int roadFromLevel = 2;
    @ConfigDoc(value = "Most road blocks laid per placed block.", impact = "Higher values lay longer stretches at once.")
    int roadBlocks = 8;
    @ConfigDoc(value = "Blocks per drawn guide segment.", impact = "Lower values follow the ground more closely but draw more lines.")
    int segmentBlocks = 4;
    @ConfigDoc(value = "How long the guide stays, in milliseconds.", impact = "Higher values keep the guide up longer.")
    long guideMillis = 60_000L;
  }
}
