package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/** Rift leading Architect, first ability: a pearl that sets you down over a drop lays a tinted glass floor under you. */
public final class LandingPad extends PairAbility<LandingPad.Config> {
  private static final Id LAVA = Id.minecraft("lava");

  private final ArchitectTemporaryBlocks floor = new ArchitectTemporaryBlocks(this, "rift-landing-pad",
      (BlockRef block) -> fx(block.location().add(0.5D, 0.5D, 0.5D), FxPriority.TRAIL, FxKind.AESTHETIC, null)
          .burst(Particles.ASH, 4, 0.2D)
          .sound(Sounds.BLOCK_DEEPSLATE_BREAK, 0.6F, 1F));

  public LandingPad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    floor.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    floor.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().widthByLevel, level);
    statLore(v, width + " x " + width, 1);
    statLore(v, Format.duration(getConfig().floorMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isPearl(e)) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    floor.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    floor.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    floor.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    floor.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    floor.on(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    if (!overDrop(at)) {
      return Outcome.MISSED;
    }
    int width = byLevel(getConfig().widthByLevel, use.level());
    int half = width / 2;
    int y = at.blockY() - 1;
    int ticks = (int) Math.max(1L, getConfig().floorMillis / 50L);
    int placed = 0;
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        if (floor.raise(player, at.world().blockAt(at.blockX() + dx, y, at.blockZ() + dz), ticks)) {
          placed++;
        }
      }
    }
    if (placed == 0) {
      return Outcome.MISSED;
    }
    player.setFallDistance(0F);
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(velocity.x(), Math.max(0D, velocity.y()), velocity.z()));
    fx(at, FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .ring(Particles.REVERSE_PORTAL, 0.4D + half, 12, 0D)
        .sound(Sounds.BLOCK_DEEPSLATE_PLACE, 0.7F, 1.2F);
    return Outcome.INSTANT;
  }

  private boolean overDrop(Loc at) {
    WorldRef world = at.world();
    for (int depth = 1; depth <= getConfig().dropDepth; depth++) {
      BlockRef below = world.blockAt(at.blockX(), at.blockY() - depth, at.blockZ());
      if (LAVA.equals(below.type())) {
        return true;
      }
      if (!below.isPassable()) {
        return false;
      }
    }
    return true;
  }

  @ConfigDescription("A pearl that sets you down over a drop or lava lays a tinted glass floor under your feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the floor in blocks at levels 1, 2 and 3; odd numbers center it on you.", impact = "Higher values lay a wider floor.")
    int[] widthByLevel = {1, 3, 3};
    @ConfigDoc(value = "How long the floor stands, in milliseconds.", impact = "Higher values give more time to step off.")
    long floorMillis = 5_000L;
    @ConfigDoc(value = "Blocks of open air under you that count as a drop.", impact = "Higher values lay floors only over deeper drops.")
    int dropDepth = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 5_000L, 0L};
    }
  }
}
