package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Seaborne, third ability: a shovel dig under water marks the natural chests, barrels and
 * suspicious sand or gravel buried around it for a while, as Deep Salvager marks them.
 */
public final class RiverbedBurrow extends PairAbility<RiverbedBurrow.Config> {
  private static final Rgb CHEST_GLOW = new Rgb(120, 210, 230);
  private final Map<UUID, Long> lastScan = new ConcurrentHashMap<>();

  public RiverbedBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef dug = e.block();
    if (!Digging.shovelDig(e) || !(player.isInWater() || DryDig.wet(dug)) || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastScan.get(player.uuid());
    if (last != null && now - last < getConfig().scanGapMillis) {
      return;
    }
    lastScan.put(player.uuid(), now);
    fire(player, null, dug.location(), false, dug);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastScan.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null || !player.world().uid().equals(dug.world().uid())) {
      return Outcome.MISSED;
    }
    List<BlockRef> found = finds(player.world(), dug, byLevel(getConfig().radiusByLevel, use.level()));
    if (found.isEmpty()) {
      return Outcome.MISSED;
    }
    if (ExcavationFidelity.marks(player)) {
      for (BlockRef container : found) {
        ExcavationFidelity.outline(getId().toString(), "chest-" + container.x() + ":" + container.y() + ":"
            + container.z(), player, container.location(), CHEST_GLOW, getConfig().markTicks);
      }
      fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_BARREL_CLOSE, 0.6F, 1.2F);
      return Outcome.INSTANT;
    }
    for (BlockRef container : found) {
      ViewerDisplayPort.current().showBlock(getId().toString(), "chest-" + container.x() + ":" + container.y() + ":"
          + container.z(), player, container.location(), container.state(), CHEST_GLOW, getConfig().markTicks);
    }
    fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_BARREL_CLOSE, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /**
   * Natural chests and barrels within {@code radius} of the dug block, then suspicious sand and gravel, at most the
   * configured count. Player-placed blocks are never marked, so it cannot find someone's hidden storage.
   */
  private List<BlockRef> finds(WorldRef world, BlockRef dug, double radius) {
    List<BlockRef> containers = new ArrayList<>();
    List<BlockRef> suspicious = new ArrayList<>();
    Loc center = dug.center();
    int minX = (int) Math.floor((dug.x() - radius) / 16D);
    int maxX = (int) Math.floor((dug.x() + radius) / 16D);
    int minZ = (int) Math.floor((dug.z() - radius) / 16D);
    int maxZ = (int) Math.floor((dug.z() + radius) / 16D);
    for (int cx = minX; cx <= maxX; cx++) {
      for (int cz = minZ; cz <= maxZ; cz++) {
        if (!world.isChunkLoaded(cx, cz)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(cx, cz)) {
          boolean container = Digging.is(block.type(), "chest", "trapped_chest", "barrel");
          if ((!container && !Digging.is(block.type(), "suspicious_sand", "suspicious_gravel"))
              || block.center().distance(center) > radius || Mutations.farmed(block)) {
            continue;
          }
          (container ? containers : suspicious).add(block);
        }
      }
    }
    containers.addAll(suspicious);
    return containers.size() > getConfig().maxMarks ? containers.subList(0, getConfig().maxMarks) : containers;
  }

  @ConfigDescription("A shovel dig under water marks the natural chests, barrels and suspicious sand around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the dig searched at levels 1, 2 and 3.", impact = "Higher values find more distant caches.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most blocks marked by one dig.", impact = "Higher values mark more at a small cost.")
    int maxMarks = 8;
    @ConfigDoc(value = "Ticks the marks stay up.", impact = "Higher values keep the caches lit longer.")
    int markTicks = 200;
    @ConfigDoc(value = "Milliseconds between two searches by one player, found or not.", impact = "Lower values search more often at a small cost.")
    long scanGapMillis = 2000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 8000L, 5000L};
    }
  }
}
