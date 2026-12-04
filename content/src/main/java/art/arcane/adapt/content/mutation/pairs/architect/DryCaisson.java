package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Architect leading Seaborne, first ability: a Builder's Wand fill underwater pumps out the water it closes in around
 * you, so a sealed box becomes a dry room on the sea floor. From level 2 you dig with Turtle Miner's haste inside it.
 */
public final class DryCaisson extends PairAbility<DryCaisson.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Id HASTE = Id.minecraft("haste");
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
      BlockFace.UP, BlockFace.DOWN};

  public DryCaisson(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sponge"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().waterByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (!WATER.equals(e.replacedState().type()) || getActiveLevel(player) <= 0 || !WandFace.armed(player)) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false), getConfig().settleTicks);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef feet = player.world().blockAt(player.location());
    List<BlockRef> enclosed = enclosedWater(feet, byLevel(getConfig().waterByLevel, use.level()));
    if (enclosed.isEmpty()) {
      return Outcome.MISSED;
    }
    for (BlockRef water : enclosed) {
      if (canBlockBreak(player, water.location())) {
        water.setType(Id.minecraft("air"), false);
      }
    }
    if (use.level() >= 2) {
      player.addEffect(EffectInstance.of(HASTE, getConfig().hasteTicks, 0));
    }
    cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.DRAIN), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .burst(Particles.BUBBLE_POP, 20, 1.5D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 0.6F));
    return Outcome.INSTANT;
  }

  /** The water connected to {@code start}, when it is closed in and no more than {@code most} blocks; else empty. */
  static List<BlockRef> enclosedWater(BlockRef start, int most) {
    List<BlockRef> found = new ArrayList<>();
    if (!WATER.equals(start.type()) && !WATER.equals(start.relative(BlockFace.UP).type())) {
      return found;
    }
    BlockRef first = WATER.equals(start.type()) ? start : start.relative(BlockFace.UP);
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(first);
    seen.add(first);
    while (!open.isEmpty()) {
      BlockRef next = open.poll();
      found.add(next);
      if (found.size() > most) {
        return List.of();
      }
      for (BlockFace side : SIDES) {
        BlockRef neighbor = next.relative(side);
        if (seen.add(neighbor) && (WATER.equals(neighbor.type()) || neighbor.type().path().equals("seagrass")
            || neighbor.type().path().equals("kelp") || neighbor.type().path().equals("kelp_plant"))) {
          open.add(neighbor);
        }
      }
    }
    return found;
  }

  @ConfigDescription("A Builder's Wand fill underwater pumps out the water it closes in around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most water blocks pumped out at levels 1, 2 and 3; a bigger body of water is left alone.", impact = "Higher values dry bigger rooms.")
    int[] waterByLevel = {24, 48, 64};
    @ConfigDoc(value = "Ticks after the fill before the room is pumped, so the wand can finish.", impact = "Higher values wait longer for big fills.")
    int settleTicks = 20;
    @ConfigDoc(value = "Ticks of Turtle Miner's haste given inside the dried room from level 2.", impact = "Higher values keep the haste longer.")
    int hasteTicks = 400;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 10_000L};
    }
  }
}
