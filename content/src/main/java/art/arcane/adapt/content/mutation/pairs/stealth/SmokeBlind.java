package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Architect, first ability: a Smoke Pellet cloud also raises a ring of tinted glass where it lands, as
 * Magic Foundation raises its blocks. Mobs outside cannot see in, and the glass melts away and drops nothing.
 */
public final class SmokeBlind extends SmokeAbility<SmokeBlind.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  private final Map<String, BlockRef> placed = new ConcurrentHashMap<>();

  public SmokeBlind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (placed.remove(key(e.block())) != null) {
      e.setDropItems(false);
      e.setExperience(0);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    WorldRef world = cloud.center().world();
    BlockRef ground = world.blockAt(cloud.center());
    while (ground.y() > world.minHeight() && ground.isPassable() && ground.relative(0, -1, 0).isPassable()
        && cloud.center().blockY() - ground.y() < 4) {
      ground = ground.relative(0, -1, 0);
    }
    int radius = Math.max(2, (int) Math.round(cloud.radius()));
    int height = byLevel(getConfig().heightByLevel, use.level());
    List<BlockRef> ring = new ArrayList<>();
    for (int step = 0; step < radius * 8 && ring.size() < getConfig().maxBlocks; step++) {
      double angle = (Math.PI * 2D * step) / (radius * 8D);
      int dx = (int) Math.round(Math.cos(angle) * radius);
      int dz = (int) Math.round(Math.sin(angle) * radius);
      for (int dy = 0; dy < height; dy++) {
        BlockRef block = ground.relative(dx, dy, dz);
        if (block.isAir() && !placed.containsKey(key(block)) && canBlockPlace(player, block.location())) {
          if (StealthDeclarations.SMOKE_WALL.place(block, (int) (byLevel(getConfig().lastMillisByLevel, use.level()) / 50L))) {
            continue;
          }
          block.setType(TINTED_GLASS, false);
          placed.put(key(block), block);
          ring.add(block);
        }
      }
    }
    if (ring.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().lastMillisByLevel, use.level()) / 50L);
    AdaptApi.scheduler().runAt(cloud.center(), () -> melt(ring), ticks);
    return Outcome.INSTANT;
  }

  private void melt(List<BlockRef> ring) {
    for (BlockRef block : ring) {
      if (placed.remove(key(block)) != null && TINTED_GLASS.equals(block.type())) {
        block.setType(Id.minecraft("air"), false);
      }
    }
  }

  private static String key(BlockRef block) {
    BlockPos pos = block.pos();
    return block.world().uid() + ":" + pos.x() + ":" + pos.y() + ":" + pos.z();
  }

  @Override
  public void unregister() {
    melt(List.copyOf(placed.values()));
    super.unregister();
  }

  @ConfigDescription("A Smoke Pellet cloud raises a short-lived ring of tinted glass where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Height of the glass ring in blocks at levels 1, 2 and 3.", impact = "Higher values block more sight lines.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long the ring stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you hidden longer.")
    long[] lastMillisByLevel = {3_000L, 5_000L, 8_000L};
    @ConfigDoc(value = "Most glass blocks one ring places.", impact = "Bounds the blocks a single throw changes.")
    int maxBlocks = 96;
  }
}
