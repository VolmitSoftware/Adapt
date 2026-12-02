package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Stealth leading Architect, first ability: a Smoke Pellet cloud also raises a ring of tinted glass where it lands, as
 * Magic Foundation raises its blocks. Mobs outside cannot see in, and the glass cannot be mined, pushed or blown up
 * before it melts away.
 */
public final class SmokeBlind extends SmokeAbility<SmokeBlind.Config> {
  private final ArchitectTemporaryBlocks glass = new ArchitectTemporaryBlocks(this, "stealth-smoke-blind",
      (BlockRef block) -> {
      });

  public SmokeBlind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    glass.recoverLoadedChunks();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    glass.on(e);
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
    int ticks = (int) (byLevel(getConfig().lastMillisByLevel, use.level()) / 50L);
    int raised = 0;
    for (int step = 0; step < radius * 8 && raised < getConfig().maxBlocks; step++) {
      double angle = (Math.PI * 2D * step) / (radius * 8D);
      int dx = (int) Math.round(Math.cos(angle) * radius);
      int dz = (int) Math.round(Math.sin(angle) * radius);
      for (int dy = 0; dy < height; dy++) {
        BlockRef block = ground.relative(dx, dy, dz);
        if (!block.isAir() || !canBlockPlace(player, block.location())) {
          continue;
        }
        if (StealthDeclarations.SMOKE_WALL.place(block, ticks) || glass.raise(player, block, ticks)) {
          raised++;
        }
      }
    }
    return raised > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Override
  public void unregister() {
    glass.clear();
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
