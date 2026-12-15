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
import art.arcane.adapt.platform.event.block.BlockFadeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Stealth leading Architect, first ability. Tinted glass folds around the pellet's landing spot.
 * The two lower courses block sight until the cover expires, even as the crest recedes.
 */
public final class SmokeBlind extends SmokeAbility<SmokeBlind.Config> {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final BlockFace[] FACINGS = {BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST};
  // The top edge of the plan faces downrange. Both marks give cover at eye level.
  // The taller panels (#) overlap the lower returns (+) at the bends.
  private static final String[] SCREEN = {
      "....####.",
      "..##...#.",
      ".#.....+.",
      ".#......+",
      "+.......+",
      "+......##",
      "+......#.",
      ".++..##..",
      "...++...."
  };
  private static final int CENTER = SCREEN.length / 2;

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

  /** A few seconds of shade should not leave a trail of dirt in grass or mycelium. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockFadeEvent e) {
    if (!DIRT.equals(e.newState().type()) || e.block().y() + 1 >= e.block().world().maxHeight()) {
      return;
    }
    BlockRef above = e.block().relative(0, 1, 0);
    if (glass.contains(above) || StealthDeclarations.SMOKE_WALL.is(above)) {
      e.setCancelled(true);
    }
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
    int height = Math.min(byLevel(getConfig().heightByLevel, use.level()), world.maxHeight() - ground.y());
    int ticks = (int) (byLevel(getConfig().lastMillisByLevel, use.level()) / 50L);
    BlockFace front = FACINGS[Math.floorMod(Math.round(player.location().yaw() / 90F), FACINGS.length)];
    int budget = getConfig().maxBlocks;
    int raised = 0;
    // Spend the budget on the continuous lower wall before adding any taller panels.
    for (int dy = 0; dy < height && raised < budget; dy++) {
      for (int row = 0; row < SCREEN.length; row++) {
        int ahead = scale(CENTER - row, radius);
        int life = dy < 2 ? ticks : Math.max(1, ticks - row - 1);
        for (int column = 0; column < SCREEN[row].length() && raised < budget; column++) {
          char panel = SCREEN[row].charAt(column);
          if (panel == '.' || (panel == '+' && dy >= 2)) {
            continue;
          }
          int side = scale(column - CENTER, radius);
          BlockRef block = ground.relative(ahead * front.dx() - side * front.dz(), dy, ahead * front.dz() + side * front.dx());
          if (!block.isAir() || !canBlockPlace(player, block.location())) {
            continue;
          }
          if (StealthDeclarations.SMOKE_WALL.place(block, life) || glass.raise(player, block, life)) {
            raised++;
          }
        }
      }
    }
    return raised > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static int scale(int offset, int radius) {
    return (int) Math.round(offset * (double) radius / CENTER);
  }

  @Override
  public void unregister() {
    glass.clear();
    super.unregister();
  }

  @ConfigDescription("A Smoke Pellet raises a temporary screen of tinted glass around the cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Peak height of the screen in blocks at levels 1, 2 and 3.", impact = "Higher values block more sight lines.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long the lower wall stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you hidden longer.")
    long[] lastMillisByLevel = {3_000L, 5_000L, 8_000L};
    @ConfigDoc(value = "Most glass blocks one screen places.", impact = "Bounds the blocks a single throw changes.")
    int maxBlocks = 96;
  }
}
