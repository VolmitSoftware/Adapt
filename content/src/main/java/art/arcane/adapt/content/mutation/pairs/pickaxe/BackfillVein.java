package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Architect, third ability: the holes a Veinminer chain leaves are filled with cobblestone. */
public final class BackfillVein extends PairAbility<BackfillVein.Config> {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id COBBLED_DEEPSLATE = Id.minecraft("cobbled_deepslate");
  private final Map<UUID, List<Hole>> pending = new ConcurrentHashMap<>();

  public BackfillVein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().holesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (!PickaxeSignals.veinBreak(e) || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef block = e.block();
    boolean deepslate = block.type().path().startsWith("deepslate");
    List<Hole> holes = pending.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayList<>());
    if (holes.isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> settle(player), 1);
    }
    if (holes.size() < Math.max(1, getConfig().maxTracked)) {
      holes.add(new Hole(block, deepslate));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  private void settle(PlayerRef player) {
    List<Hole> holes = pending.remove(player.uuid());
    if (holes != null && !holes.isEmpty()) {
      fire(player, null, holes.getFirst().block().location(), false, new Vein(holes));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vein vein = context(Vein.class);
    if (vein == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int limit = byLevel(getConfig().holesByLevel, use.level());
    if (BreakWavePort.current().available()) {
      List<Hole> holes = vein.holes();
      for (int index = 0; index < Math.min(limit, holes.size()); index++) {
        Hole hole = holes.get(index);
        AdaptApi.scheduler().runEntity(player, () -> fill(player, hole), getConfig().riseDelayTicks + index);
      }
      return holes.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
    }
    int filled = 0;
    for (Hole hole : vein.holes()) {
      if (filled >= limit) {
        break;
      }
      BlockRef block = hole.block();
      if (!block.isAir() || occupied(player, block) || !canBlockPlace(player, block.location())) {
        continue;
      }
      Id fill = take(player, hole.deepslate());
      if (fill == null) {
        break;
      }
      block.setType(fill, true);
      XpProvenance.recordPlacement(block);
      filled++;
      fx(block.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.CLOUD, 2, 0, 0, 0, 0.2D, 0.01D);
    }
    return filled > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static Id take(PlayerRef player, boolean deepslate) {
    Id first = deepslate ? COBBLED_DEEPSLATE : COBBLESTONE;
    Id second = deepslate ? COBBLESTONE : COBBLED_DEEPSLATE;
    if (player.inventory().removeItem(first, 1) > 0) {
      return first;
    }
    return player.inventory().removeItem(second, 1) > 0 ? second : null;
  }

  private static boolean occupied(PlayerRef player, BlockRef block) {
    int x = player.location().blockX();
    int y = player.location().blockY();
    int z = player.location().blockZ();
    return block.x() == x && block.z() == z && (block.y() == y || block.y() == y + 1);
  }

  record Hole(BlockRef block, boolean deepslate) {
  }

  record Vein(List<Hole> holes) {
  }

  private void fill(PlayerRef player, Hole hole) {
    BlockRef block = hole.block();
    if (!player.isOnline() || !block.isAir() || occupied(player, block) || !canBlockPlace(player, block.location())) {
      return;
    }
    Id fill = take(player, hole.deepslate());
    if (fill == null) {
      return;
    }
    block.setType(fill, true);
    XpProvenance.recordPlacement(block);
    cue(block.center(), new FxCue(PickaxesDeclarations.CUE_BACKFILL, FxArgs.builder().id("block", fill).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 2, 0, 0, 0, 0.2D, 0.01D)
        .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
  }

  @ConfigDescription("Holes a Veinminer chain leaves are filled with cobblestone or cobbled deepslate from your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the vein breaks before the first hole fills, where the vein breaks as a wave.", impact = "Higher values let the wave run further ahead of the backfill.")
    int riseDelayTicks = 6;
    @ConfigDoc(value = "Holes filled after one vein at levels 1, 2 and 3.", impact = "Higher values seal bigger veins.")
    int[] holesByLevel = {8, 16, 32};
    @ConfigDoc(value = "Most holes remembered from one vein.", impact = "Higher values cost a little memory per vein.")
    int maxTracked = 64;
  }
}
