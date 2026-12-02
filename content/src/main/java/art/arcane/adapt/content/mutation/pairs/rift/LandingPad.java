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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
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
  private static final Id CUE = Id.adapt("rift/landing_pad");

  private static final Id LAVA = Id.minecraft("lava");

  private final ArchitectTemporaryBlocks floor = new ArchitectTemporaryBlocks(this, "rift-landing-pad",
      (BlockRef block) -> RiftCues.play(this, block.location().add(0.5D, 0.5D, 0.5D), RiftCues.GLASS_SHATTER,
          FxPriority.TRAIL, FxKind.AESTHETIC, null, (FxEmitter cueFx) -> cueFx
          .burst(Particles.ASH, 4, 0.2D)
          .sound(Sounds.BLOCK_DEEPSLATE_BREAK, 0.6F, 1F)));

  private static final int CRACK_TICKS = 20;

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
    int placed = RiftFidelity.registered() ? voidGlass(player, at, half, y, ticks) : 0;
    boolean registered = placed > 0;
    for (int dx = -half; !registered && dx <= half; dx++) {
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
    cue(at, new FxCue(CUE, RiftCues.radius(0.4D + half)), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.BLOCK_DEEPSLATE_PLACE, 0.7F, 1.2F);
          RiftCues.ringRig(this, at, player, 0.3D, 0.4D + half);
        });
    return Outcome.INSTANT;
  }

  /**
   * Where registered blocks exist the floor is void glass that removes itself, so no chunk journal is kept: it
   * spreads out from the tile under the feet one ring a tick, cracks through its last second and breaks into shards.
   */
  private int voidGlass(PlayerRef player, Loc at, int half, int y, int ticks) {
    BlockRef center = at.world().blockAt(at.blockX(), y, at.blockZ());
    if (!center.isAir() || !canBlockPlace(player, center.location())
        || !RiftDeclarations.VOID_GLASS.place(center, ticks)) {
      return 0;
    }
    crack(center, ticks);
    int placed = 1;
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        int ring = Math.max(Math.abs(dx), Math.abs(dz));
        BlockRef block = at.world().blockAt(at.blockX() + dx, y, at.blockZ() + dz);
        if (ring == 0 || !block.isAir() || !canBlockPlace(player, block.location())) {
          continue;
        }
        if (AdaptApi.scheduler().runAt(block.location(), () -> {
          if (block.isAir() && RiftDeclarations.VOID_GLASS.place(block, Math.max(1, ticks - ring))) {
            crack(block, ticks - ring);
          }
        }, ring)) {
          placed++;
        }
      }
    }
    return placed;
  }

  private void crack(BlockRef block, int ticks) {
    int stages = 4;
    int last = Math.min(CRACK_TICKS, ticks);
    for (int stage = 1; stage < stages; stage++) {
      int phase = stages - stage;
      long delay = Math.max(1L, ticks - last + ((long) last * stage / stages));
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (RiftDeclarations.VOID_GLASS.is(block)) {
          RiftDeclarations.VOID_GLASS.setState(block, "phase", phase);
        }
      }, delay);
    }
    AdaptApi.scheduler().runAt(block.location(), () -> RiftCues.play(this, block.center(), RiftCues.TEAR, null,
        (FxEmitter cueFx) -> cueFx.burst(Particles.REVERSE_PORTAL, 4, 0.3D)), Math.max(1L, ticks - 1L));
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
