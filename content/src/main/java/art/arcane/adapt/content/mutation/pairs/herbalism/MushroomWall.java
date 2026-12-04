package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Blocking, second ability: sneak-placing a mushroom with a shield in your other hand grows a wall
 * of mushroom blocks in front of you for a while instead of Spore Bloom's carpet. Where blocks are not registered the
 * wall is plain mushroom blocks kept by Architect's temporary blocks, so it cannot be mined, pushed or blown up and is
 * cleared after a restart.
 */
public final class MushroomWall extends PairAbility<MushroomWall.Config> {
  private static final Id RED = Id.minecraft("red_mushroom");
  private static final Id BROWN = Id.minecraft("brown_mushroom");
  private static final Id RED_BLOCK = Id.minecraft("red_mushroom_block");
  private static final Id BROWN_BLOCK = Id.minecraft("brown_mushroom_block");
  private static final int HEIGHT = 2;
  private static final double AHEAD = 2D;
  private static final int ROW_TICKS = 3;
  private final ArchitectTemporaryBlocks walls = new ArchitectTemporaryBlocks(this, "herbalism-mushroom-wall",
      List.of(RED_BLOCK, BROWN_BLOCK), (BlockRef block) -> {
      });

  public MushroomWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_mushroom_block"));
    requires(HerbalismSporeBloom.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    walls.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    walls.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(super.cooldownMillis(level), byLevel(getConfig().lastsMillisByLevel, level));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    ItemRef placed = e.itemInHand();
    if (!player.isSneaking() || !ItemKinds.isItem(placed) || !(RED.equals(placed.type()) || BROWN.equals(placed.type()))
        || !shielded(player) || getActiveLevel(player) <= 0 || HerbalismParts.level(HerbalismSporeBloom.ID, player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 facing = player.location().direction();
    Vec3 forward = new Vec3(facing.x(), 0D, facing.z()).normalize();
    if (forward.equals(Vec3.ZERO)) {
      return Outcome.MISSED;
    }
    Vec3 side = new Vec3(-forward.z(), 0D, forward.x());
    Id wall = RED.equals(e.itemInHand().type()) ? RED_BLOCK : BROWN_BLOCK;
    int width = byLevel(getConfig().widthByLevel, use.level());
    BlockRef base = player.world().blockAt(player.location().add(forward.multiply(AHEAD)));
    List<BlockRef> grown = new ArrayList<>();
    for (int column = 0; column < width; column++) {
      double offset = column - ((width - 1) / 2D);
      BlockRef foot = player.world().blockAt(base.location().add(side.multiply(offset)).add(0.5D, 0D, 0.5D));
      for (int dy = 0; dy < HEIGHT; dy++) {
        BlockRef spot = foot.relative(0, dy, 0);
        if (spot.isAir() && canBlockPlace(player, spot.location()) && ProtectionProbes.attemptBlockPlaceProbe(player, spot)) {
          grown.add(spot);
        }
      }
    }
    int lifetimeTicks = (int) (byLevel(getConfig().lastsMillisByLevel, use.level()) / 50L);
    if (grown.isEmpty() || !(Declarations.registered() ? grow(grown, lifetimeTicks) : raise(player, grown, wall, lifetimeTicks))) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.inventory().removeSimilar(e.itemInHand().copyWithAmount(1), 1);
    cue(base.center(), new FxCue(Id.adapt("herbalism/spore_wall"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.SPORE_BLOSSOM_AIR, 12, 1D));
    return Outcome.INSTANT;
  }

  /** Grows registered wall blocks row by row that remove themselves and leave no drops. */
  private static boolean grow(List<BlockRef> spots, int lifetimeTicks) {
    for (BlockRef spot : spots) {
      int row = spot.y() - spots.get(0).y();
      if (row <= 0) {
        HerbalismDeclarations.MUSHROOM_WALL.place(spot, lifetimeTicks);
      } else {
        AdaptApi.scheduler().runAt(spot.location(), () -> {
          if (spot.isAir()) {
            HerbalismDeclarations.MUSHROOM_WALL.place(spot, Math.max(1, lifetimeTicks - (row * ROW_TICKS)));
          }
        }, (long) row * ROW_TICKS);
      }
    }
    return true;
  }

  private boolean raise(PlayerRef player, List<BlockRef> spots, Id wall, int lifetimeTicks) {
    boolean raised = false;
    for (BlockRef spot : spots) {
      raised |= walls.raise(player, spot, lifetimeTicks, wall);
    }
    return raised;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    walls.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    walls.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    walls.on(e);
  }

  private static boolean shielded(PlayerRef player) {
    return player.isBlocking() || BlockingShields.isShield(player.inventory().offHand());
  }

  @ConfigDescription("Spore Bloom with a shield in hand grows a short-lived mushroom wall in front of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more of the front.")
    int[] widthByLevel = {3, 4, 5};
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in milliseconds; also the least time before the next wall.", impact = "Higher values keep the cover up longer.")
    long[] lastsMillisByLevel = {10_000L, 15_000L, 20_000L};
  }
}
