package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.architect.TemporaryBlockJournal;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Architect, third ability: while you ride a strider, Magic Foundation lays a basalt path under it
 * across lava, so the strider can bring others across. The path melts back to lava a while later; each block is
 * journaled, so a crash cannot leave the path behind.
 */
public final class StriderPaver extends PairAbility<StriderPaver.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id BASALT = Id.minecraft("basalt");
  private final Map<Spot, BlockStateRef> paved = new ConcurrentHashMap<>();
  private final Map<UUID, Spot> ridden = playerState();
  private final TemporaryBlockJournal journal = new TemporaryBlockJournal(this, "nether-strider-paver",
      (BlockRef block, int tag) -> {
        paved.remove(Spot.of(block));
        TemporaryBlocks.release(block);
        if (BASALT.equals(block.type())) {
          block.setType(LAVA, false);
        }
      });

  public StriderPaver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> ride(player));
      }
    }
  }

  /** Paves once the strider the player rides reaches a new block. A ridden player fires no move events. */
  void ride(PlayerRef player) {
    LivingRef strider = getActiveLevel(player) > 0 ? NetherKit.strider(player) : null;
    if (strider == null) {
      ridden.remove(player.uuid());
      return;
    }
    Spot at = Spot.of(strider.world().blockAt(strider.location()));
    if (!at.equals(ridden.put(player.uuid(), at))) {
      fire(player, null, strider.location(), false, strider);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    journal.on(e);
  }

  @Override
  protected void onRuntimeActivated() {
    journal.recoverLoadedChunks();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (!paved.isEmpty() && paved.containsKey(Spot.of(e.block()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    if (!paved.isEmpty() && paved.containsKey(Spot.of(e.block()))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef strider = context(LivingRef.class);
    if (strider == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 ahead = strider.location().direction().withY(0D);
    if (ahead.lengthSquared() <= 1.0E-6D) {
      ahead = player.location().direction().withY(0D);
    }
    if (ahead.lengthSquared() <= 1.0E-6D) {
      return Outcome.MISSED;
    }
    ahead = ahead.normalize();
    int width = Math.max(1, byLevel(getConfig().widthByLevel, use.level()));
    BlockRef floating = strider.world().blockAt(strider.location());
    BlockRef center = LAVA.equals(floating.type()) ? floating : floating.relative(0, -1, 0);
    Box body = strider.boundingBox();
    int laid = 0;
    for (int forward = 0; forward <= getConfig().lead; forward++) {
      for (int side = -((width - 1) / 2); side <= width / 2; side++) {
        int dx = (int) Math.round((ahead.x() * forward) - (ahead.z() * side));
        int dz = (int) Math.round((ahead.z() * forward) + (ahead.x() * side));
        BlockRef block = center.relative(dx, 0, dz);
        if (!blockBox(block).overlaps(body) && pave(player, block)) {
          laid++;
        }
      }
    }
    if (laid <= 0) {
      return Outcome.MISSED;
    }
    int puffs = Math.min(8, laid * 2);
    cue(center.center().add(0D, 1D, 0D), new FxCue(NetherDeclarations.Cues.STRIDER_PAVE, FxArgs.builder()
            .integer("laid", laid).vector("ahead", ahead).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, puffs, 0.6D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    journal.stop();
    for (Map.Entry<Spot, BlockStateRef> path : paved.entrySet()) {
      WorldRef world = AdaptApi.platform().host().world(path.getKey().world());
      if (world != null) {
        BlockRef block = world.blockAt(path.getKey().pos());
        TemporaryBlocks.release(block);
        if (BASALT.equals(block.type())) {
          block.setState(path.getValue(), false);
        }
        journal.unjournal(block);
      }
    }
    paved.clear();
    super.unregister();
  }

  private static Box blockBox(BlockRef block) {
    return new Box(block.x(), block.y(), block.z(), block.x() + 1D, block.y() + 1D, block.z() + 1D);
  }

  private boolean pave(PlayerRef player, BlockRef block) {
    if (!LAVA.equals(block.type()) || paved.size() >= getConfig().maxPaved || paved.containsKey(Spot.of(block))
        || !canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    int ticks = Math.max(1, getConfig().pathTicks);
    if (NetherDeclarations.Blocks.COOLED_BASALT.place(block, ticks)) {
      TemporaryBlocks.hold(block);
      AdaptApi.scheduler().runAt(block.location(), () -> TemporaryBlocks.release(block), ticks);
      return true;
    }
    if (!journal.journal(block)) {
      return false;
    }
    Spot spot = Spot.of(block);
    paved.put(spot, block.state());
    TemporaryBlocks.hold(block);
    block.setType(BASALT, false);
    AdaptApi.scheduler().runAt(block.location(), () -> melt(block, spot), ticks);
    return true;
  }

  private void melt(BlockRef block, Spot spot) {
    BlockStateRef lava = paved.remove(spot);
    if (lava == null) {
      return;
    }
    TemporaryBlocks.release(block);
    if (BASALT.equals(block.type())) {
      block.setState(lava, false);
    }
    journal.unjournal(block);
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.pos());
    }
  }

  @ConfigDescription("Riding a strider lays a basalt path under it across lava that melts back later.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the path in blocks, at levels 1, 2 and 3.", impact = "Higher values leave room for others beside the strider.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks of path laid ahead of the strider.", impact = "Higher values pave further ahead.")
    int lead = 2;
    @ConfigDoc(value = "How long the path stays before it melts back to lava, in ticks.", impact = "Higher values let others cross later.")
    int pathTicks = 400;
    @ConfigDoc(value = "Most path blocks standing at once across the server.", impact = "Higher values allow longer paths at some cost.")
    int maxPaved = 512;
  }
}
