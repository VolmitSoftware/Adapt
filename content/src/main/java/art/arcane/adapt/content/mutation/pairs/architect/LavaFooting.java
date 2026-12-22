package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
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
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Architect leading Nether, first ability: Magic Foundation over lava lays smooth basalt drawn from the lava itself, at
 * no cost to its budget, and you never catch fire standing on it. It melts back after you step off.
 */
public final class LavaFooting extends PairAbility<LavaFooting.Config> {
  private static final Id SURFACE = Id.adapt("architect/lava_footing");
  private static final int SURFACE_TICKS = 40;
  private static final double SURFACE_REACH = 1.5D;
  private static final long REFRESH_MILLIS = 250L;
  private static final AtomicInteger STAMPS = new AtomicInteger();
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id BASALT = Id.minecraft("smooth_basalt");
  /** Basalt standing in each chunk, so basalt a crash leaves behind melts when its chunk next loads. */
  private static final DataKey<int[]> JOURNAL = DataKey.adapt("architect-lava-footing", DataCodecs.INT_ARRAY);
  private static final int MAX_JOURNALED = 4096;
  private final ArchitectBlockMarks basalt = new ArchitectBlockMarks();
  private final Map<UUID, Integer> laid = playerState();
  private final Map<UUID, Crust> crusts = playerState();

  public LavaFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smooth_basalt"));
    requires(ArchitectFoundation.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        recoverLater(world, chunk);
      }
    }
  }

  @Override
  public void unregister() {
    for (BlockRef block : basalt.clear()) {
      release(block, chunkData(block));
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.LOAD) {
      recoverLater(e.world(), e.chunk());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      laid.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef under = Footing.under(player);
    if (basalt.contains(under)) {
      player.setFireTicks(0);
      return;
    }
    if (ArchitectFoundation.holding(player) && source(under) && Footing.using(player)) {
      fire(player, null, under.center(), false, under);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (basalt.contains(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (basalt.contains(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    basalt.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    basalt.spare(e.blocks());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef lava = context(BlockRef.class);
    PlayerRef player = use.player();
    int used = laid.getOrDefault(player.uuid(), 0);
    if (lava == null || !source(lava) || used >= byLevel(getConfig().blocksByLevel, use.level())
        || !canBlockPlace(player, lava.location())) {
      return Outcome.MISSED;
    }
    SurfacePort surfaces = SurfacePort.current();
    if (surfaces.available() && surfaces.grant(player, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, SURFACE_REACH,
        SURFACE_TICKS)).isPresent()) {
      laid.put(player.uuid(), used + 1);
      crust(player, lava);
      return Outcome.INSTANT;
    }
    if (!journal(lava)) {
      return Outcome.MISSED;
    }
    lava.setType(BASALT, false);
    basalt.add(lava);
    TemporaryBlocks.hold(lava);
    laid.put(player.uuid(), used + 1);
    melt(player, lava);
    fx(lava.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .burst(Particles.SMOKE, 4, 0.3D)
        .sound(Sounds.BLOCK_BASALT_BREAK, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /** The crust cell last sent for a player and when. */
  record Crust(BlockRef cell, long sentMillis) {
  }

  /** Sends the basalt crust for the cell under {@code player}: on entering a cell, then as a refresh at most every 5 ticks. */
  private void crust(PlayerRef player, BlockRef lava) {
    long now = System.currentTimeMillis();
    Crust last = crusts.get(player.uuid());
    boolean entered = last == null || !last.cell().equals(lava);
    if (!sends(last, lava, now)) {
      return;
    }
    crusts.put(player.uuid(), new Crust(lava, now));
    FxArgs args = FxArgs.builder().integer("ticks", SURFACE_TICKS).number("reach", SURFACE_REACH)
        .entity("owner", player.uuid()).integer("stamp", STAMPS.incrementAndGet())
        .text("key", lava.x() + "," + lava.y() + "," + lava.z()).build();
    cue(lava.center(), new FxCue(ArchitectDeclarations.Cues.BASALT_CRUST, args), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          if (entered) {
            fallback.particle(Particles.SMOKE, 2, 0D, 0.45D, 0D, 0.3D, 0D).sound(Sounds.BLOCK_BASALT_BREAK, 0.6F, 1.2F);
          }
        });
    if (entered) {
      slab(player, lava);
    }
  }

  /** Whether a crust cue goes out for {@code cell} at {@code now} after {@code last}: a new cell, or a 5-tick refresh. */
  static boolean sends(@Nullable Crust last, BlockRef cell, long now) {
    return last == null || !last.cell().equals(cell) || now - last.sentMillis() >= REFRESH_MILLIS;
  }

  /** For viewers without cues: a smooth basalt slab on the lava surface of {@code lava} that sinks once the grant runs out. */
  private void slab(PlayerRef player, BlockRef lava) {
    Loc top = new Loc(lava.world(), lava.x() + 0.5D, lava.y() + 0.875D, lava.z() + 0.5D);
    DisplayRig rig = DisplayRig.open(this, top, 32D, SURFACE_TICKS + 12, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    DisplayRef slab = rig.block(BASALT, new Transform(new Vec3(-0.5D, -0.1D, -0.5D), Quat.IDENTITY, new Vec3(1D, 0.12D, 1D),
        Quat.IDENTITY), null);
    rig.reveal();
    if (slab != null) {
      rig.later(SURFACE_TICKS, () -> rig.pose(slab, new Transform(new Vec3(-0.5D, -0.1D, -0.5D), Quat.IDENTITY,
          new Vec3(1D, 0.001D, 1D), Quat.IDENTITY), 8));
    }
    rig.later(SURFACE_TICKS + 9, rig::close);
  }

  /** Melts the basalt back to lava once nobody stands on it, checking again later while someone does. */
  private void melt(PlayerRef player, BlockRef block) {
    AdaptApi.scheduler().runAt(block.location(), () -> {
      if (!basalt.contains(block)) {
        return;
      }
      DataHolder data = chunkData(block);
      if (data != null && player.isOnline() && player.world().equals(block.world())
          && Footing.under(player).equals(block)) {
        melt(player, block);
        return;
      }
      basalt.remove(block);
      release(block, data);
    }, (int) (getConfig().meltMillis / 50L));
  }

  /** Still lava only: basalt melts back as a source, so laying it on flowing lava would make new sources. */
  private static boolean source(BlockRef block) {
    String level = block.state().property("level");
    return LAVA.equals(block.type()) && (level == null || "0".equals(level));
  }

  private static int encode(BlockRef block) {
    return ((block.y() - block.world().minHeight()) << 8) | ((block.z() & 15) << 4) | (block.x() & 15);
  }

  private static DataHolder chunkData(BlockRef block) {
    return block.world().chunkData(block.x() >> 4, block.z() >> 4);
  }

  private static boolean journal(BlockRef block) {
    DataHolder data = chunkData(block);
    if (data == null) {
      return false;
    }
    int encoded = encode(block);
    int[] journal = data.get(JOURNAL);
    if (journal == null) {
      data.set(JOURNAL, new int[]{encoded});
      return true;
    }
    for (int existing : journal) {
      if (existing == encoded) {
        return true;
      }
    }
    if (journal.length >= MAX_JOURNALED) {
      return false;
    }
    int[] grown = Arrays.copyOf(journal, journal.length + 1);
    grown[journal.length] = encoded;
    data.set(JOURNAL, grown);
    return true;
  }

  private static void release(BlockRef block, DataHolder data) {
    TemporaryBlocks.release(block);
    // An unloaded chunk keeps the recovery entry until its next load.
    if (data != null) {
      restore(block, data);
    }
  }

  private static void restore(BlockRef block, DataHolder data) {
    if (BASALT.equals(block.type())) {
      block.setType(LAVA, true);
    }
    unjournal(data, encode(block));
  }

  private static void unjournal(DataHolder data, int encoded) {
    int[] journal = data.get(JOURNAL);
    if (journal == null) {
      return;
    }
    int[] kept = Arrays.stream(journal).filter((int entry) -> entry != encoded).toArray();
    if (kept.length == 0) {
      data.remove(JOURNAL);
    } else if (kept.length != journal.length) {
      data.set(JOURNAL, kept);
    }
  }

  private void recoverLater(WorldRef world, ChunkPos chunk) {
    Loc anchor = new Loc(world, (chunk.x() << 4) + 8, world.minHeight(), (chunk.z() << 4) + 8);
    AdaptApi.scheduler().runAt(anchor, () -> recover(world, chunk), 1);
  }

  /** Melts journaled basalt no running footing holds, as a restart or crash leaves it. */
  private void recover(WorldRef world, ChunkPos chunk) {
    DataHolder data = world.chunkData(chunk.x(), chunk.z());
    if (data == null) {
      return;
    }
    int[] journal = data.get(JOURNAL);
    if (journal == null) {
      return;
    }
    for (int encoded : journal) {
      BlockRef block = world.blockAt((chunk.x() << 4) + (encoded & 15), world.minHeight() + (encoded >>> 8),
          (chunk.z() << 4) + ((encoded >>> 4) & 15));
      if (basalt.contains(block)) {
        continue;
      }
      restore(block, data);
    }
  }

  @ConfigDescription("Magic Foundation over lava lays smooth basalt that melts back after you step off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most basalt blocks laid per foundation use at levels 1, 2 and 3.", impact = "Higher values cross wider lava.")
    int[] blocksByLevel = {12, 24, 36};
    @ConfigDoc(value = "How long after you step off the basalt melts back, in milliseconds.", impact = "Higher values keep the path longer.")
    long meltMillis = 20_000L;
  }
}
