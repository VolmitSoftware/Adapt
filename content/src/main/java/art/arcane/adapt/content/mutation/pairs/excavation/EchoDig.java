package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.Earthworks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Chronos, first ability: every face you dig with a shovel is dug again a moment later, one block
 * deeper, 1, 2 or 3 times. A Landshaper face repeats whole; without Landshaper the single block does. A column stops at
 * the first cell that is not soft ground. Echoed blocks are bonus blocks: no finds and no XP. Sand and gravel around the
 * dig hang in place until the last echo is done.
 */
public final class EchoDig extends PairAbility<EchoDig.Config> {
  private static final String FACE_KEY = "excavation/echo_dig";
  private static final Id FALLING_BLOCK = Id.minecraft("falling_block");
  private static final List<BlockFace> AROUND = List.of(BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST);
  private static final int MAX_HELD = 4096;
  private final Map<UUID, Swing> swings = playerState();
  private final Map<String, Long> held = new ConcurrentHashMap<>();
  private Subscription faces = Subscription.NONE;

  /** A natural swing waiting to learn whether Landshaper carved a face with it, and which way is deeper. */
  private record Swing(BlockRef block, int dx, int dy, int dz) {
  }

  /** The cells to echo and the step one echo goes deeper. */
  private record Echo(List<BlockRef> cells, int dx, int dy, int dz) {
  }

  public EchoDig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    faces = Landshaper.onFaceDug(FACE_KEY, this::faceDug);
  }

  @Override
  public void unregister() {
    faces.cancel();
    held.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().echoesByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !Digging.naturalSwing(e)) {
      return;
    }
    boolean landshaper = Digging.level(Landshaper.ID, Landshaper.class, player) > 0;
    if (landshaper && player.isSneaking()) {
      return;
    }
    BlockRef block = e.block();
    BlockRef deeper = Faces.behind(player, block);
    Swing swing = new Swing(block, deeper.x() - block.x(), deeper.y() - block.y(), deeper.z() - block.z());
    if (!landshaper) {
      fire(player, null, block.location(), false, new Echo(List.of(block), swing.dx(), swing.dy(), swing.dz()));
      return;
    }
    swings.put(player.uuid(), swing);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (swings.remove(player.uuid(), swing) && getActiveLevel(player) > 0) {
        fire(player, null, block.location(), false, new Echo(List.of(block), swing.dx(), swing.dy(), swing.dz()));
      }
    }, Math.max(1, getConfig().faceWaitTicks));
  }

  private void faceDug(PlayerRef player, List<BlockRef> dug) {
    Swing swing = swings.remove(player.uuid());
    if (swing != null && !dug.isEmpty() && getActiveLevel(player) > 0) {
      fire(player, null, dug.get(0).location(), false, new Echo(List.copyOf(dug), swing.dx(), swing.dy(), swing.dz()));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent e) {
    if (!FALLING_BLOCK.equals(e.entity().type()) && !e.to().isAir()) {
      return;
    }
    Long until = held.get(key(e.block()));
    if (until != null && until >= System.currentTimeMillis() && falls(e.block().type())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Echo echo = context(Echo.class);
    if (echo == null || echo.cells().isEmpty()) {
      return Outcome.MISSED;
    }
    int echoes = byLevel(getConfig().echoesByLevel, use.level());
    int delay = Math.max(1, getConfig().echoDelayTicks);
    long windowEnd = System.currentTimeMillis() + ((long) echoes * delay + getConfig().holdGraceTicks) * 50L;
    List<String> keys = new ArrayList<>();
    hold(echo.cells(), windowEnd, keys);
    AdaptApi.scheduler().runEntity(use.player(), () -> release(keys),
        (long) echoes * delay + getConfig().holdGraceTicks + 1L);
    round(use.player(), echo, echo.cells(), 1, echoes, delay, windowEnd, keys);
    return Outcome.INSTANT;
  }

  /** Round {@code number}: the ring shows on the next face now and the dig lands {@code delay} ticks later. */
  private void round(PlayerRef player, Echo echo, List<BlockRef> alive, int number, int echoes, int delay,
                     long windowEnd, List<String> keys) {
    List<BlockRef> next = new ArrayList<>(alive.size());
    for (BlockRef cell : alive) {
      next.add(cell.relative(echo.dx(), echo.dy(), echo.dz()));
    }
    List<BlockRef> dig = new ArrayList<>(next.size());
    List<BlockRef> carry = new ArrayList<>(next.size());
    for (BlockRef cell : next) {
      if (cell.isAir()) {
        carry.add(cell);
      } else if (ExcavationBlocks.isShovelable(cell.type()) && !XpProvenance.isPlayerPlaced(cell)) {
        dig.add(cell);
        carry.add(cell);
      }
    }
    if (dig.isEmpty()) {
      return;
    }
    hold(dig, windowEnd, keys);
    BlockRef face = dig.get(0);
    ExcavationFidelity.cue(this, face.center(), "echo_dig", FxArgs.builder().integer("echo", number)
            .integer("cells", dig.size()).integer("ticks", delay).id("block", face.type())
            .vector("direction", new Vec3(echo.dx(), echo.dy(), echo.dz())).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.REVERSE_PORTAL, 4, 0, 0.3D, 0, 0.3D, 0.01D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5F, 0.6F));
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || getActiveLevel(player) <= 0) {
        return;
      }
      List<BlockRef> still = new ArrayList<>(dig.size());
      for (BlockRef cell : dig) {
        if (ExcavationBlocks.isShovelable(cell.type()) && !XpProvenance.isPlayerPlaced(cell)) {
          still.add(cell);
        }
      }
      if (!still.isEmpty()) {
        Earthworks.dig(this, player, still, new Earthworks.Rules(false, true, getConfig().durabilityPerBlock,
            Math.max(1, getConfig().blocksPerTick)), (BuildResult result) -> {
          if (number < echoes && result.stop() != BuildResult.Stop.TOOL_WORN
              && result.stop() != BuildResult.Stop.CANCELLED) {
            round(player, echo, carry, number + 1, echoes, delay, windowEnd, keys);
          }
        });
      }
    }, delay);
  }

  /** Marks the sand, gravel and concrete powder in the columns above and beside {@code cells} as held until {@code end}. */
  private void hold(List<BlockRef> cells, long end, List<String> keys) {
    for (BlockRef cell : cells) {
      for (BlockFace face : AROUND) {
        BlockRef next = cell.relative(face);
        for (int up = 0; up < getConfig().columnHeight && falls(next.type()) && held.size() < MAX_HELD; up++) {
          String key = key(next);
          held.put(key, end);
          keys.add(key);
          next = next.relative(BlockFace.UP);
        }
      }
    }
  }

  private void release(List<String> keys) {
    for (String key : keys) {
      held.remove(key);
    }
  }

  static boolean falls(Id type) {
    return type.isMinecraft() && (Digging.is(type, "sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel")
        || type.path().endsWith("_concrete_powder"));
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ":" + block.x() + ":" + block.y() + ":" + block.z();
  }

  @ConfigDescription("Every shovel face is dug again a moment later, one block deeper.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Echoes after each dig at levels 1, 2 and 3.", impact = "Higher values dig the face deeper per swing.")
    int[] echoesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks between a dig and each echo of it.", impact = "Higher values slow the tunnel down.")
    int echoDelayTicks = 10;
    @ConfigDoc(value = "Ticks sand and gravel stay held after the last echo.", impact = "Higher values give the dig more room before the dune moves.")
    int holdGraceTicks = 10;
    @ConfigDoc(value = "Blocks up each column above and beside a dig that are held.", impact = "Higher values hold taller dunes.")
    int columnHeight = 8;
    @ConfigDoc(value = "Shovel durability each echoed block costs.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Echoed blocks broken per tick.", impact = "Higher values finish an echo sooner at more cost per tick.")
    int blocksPerTick = 9;
    @ConfigDoc(value = "Ticks to wait for Landshaper's face report before a lone block is echoed.", impact = "Higher values forgive slow carves.")
    int faceWaitTicks = 8;
  }
}
