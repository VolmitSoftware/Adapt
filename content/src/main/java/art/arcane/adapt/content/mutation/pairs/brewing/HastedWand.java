package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Brewing leading Architect, third ability: with Haste from your own brew on you, a sneaking placement, the Builder's
 * Wand gesture, also fills the ring past the wand's own face, and each fill burns some of the Haste. The wand's own fill
 * stays as it is; this places the extra blocks beside it.
 */
public final class HastedWand extends PairAbility<HastedWand.Config> {
  private static final Id HASTE = Id.minecraft("haste");
  private static final int WAND_REACH = 1;
  private static final int GHOST_TICKS = 6;
  private static final String GHOST_CHANNEL = "brewing/hasted_wand";
  private static final Rgb HASTE_TINT = Rgb.of(0xD9C043);

  public HastedWand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraBlocksByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().hasteSpentTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !ArchitectPlacement.holding(player) || getActiveLevel(player) <= 0 || brewedHaste(player) == null) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    PlayerRef player = use.player();
    EffectInstance haste = brewedHaste(player);
    int spend = byLevel(getConfig().hasteSpentTicksByLevel, use.level());
    if (e == null || haste == null || haste.durationTicks() <= spend) {
      return Outcome.MISSED;
    }
    BlockRef against = e.against();
    BlockFace face = faceBetween(against, e.block());
    ItemRef hand = e.itemInHand();
    if (face == null || hand.isEmpty() || !hand.type().equals(e.block().type())) {
      return Outcome.MISSED;
    }
    List<BlockRef> ring = ring(against, face, byLevel(getConfig().extraBlocksByLevel, use.level()));
    if (ring.isEmpty()) {
      return Outcome.MISSED;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player);
    for (BlockRef source : ring) {
      batch.place(source.relative(face), e.block().state(), hand.copyWithAmount(1));
    }
    if (!BuildBatches.start(batch.build())) {
      return Outcome.MISSED;
    }
    MarkPort marks = MarkPort.current();
    if (marks.renders(player)) {
      MarkStyle tint = MarkStyle.outline(HASTE_TINT).filled(0.25F);
      int order = 0;
      for (BlockRef source : ring) {
        BlockRef spot = source.relative(face);
        marks.ghost(GHOST_CHANNEL, spot.x() + "," + spot.y() + "," + spot.z(), player, spot.location(),
            e.block().state(), tint, GHOST_TICKS + order++);
      }
    }
    cue(e.block().center(), FxCue.of(BrewingDeclarations.Cues.HASTE_WAVE), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
        });
    player.addEffect(Brews.withDuration(haste, haste.durationTicks() - spend));
    return Outcome.INSTANT;
  }

  private static EffectInstance brewedHaste(PlayerRef player) {
    for (EffectInstance effect : Brews.runningBrews(player)) {
      if (HASTE.equals(effect.type())) {
        return effect;
      }
    }
    return null;
  }

  /** Blocks of {@code against}'s kind on its face plane, just past the wand's reach, with air in front, nearest first. */
  private static List<BlockRef> ring(BlockRef against, BlockFace face, int limit) {
    int reach = WAND_REACH + 1 + (int) Math.ceil(Math.sqrt(limit) / 2D);
    List<BlockRef> found = new ArrayList<>();
    for (int a = -reach; a <= reach; a++) {
      for (int b = -reach; b <= reach; b++) {
        if (Math.max(Math.abs(a), Math.abs(b)) <= WAND_REACH) {
          continue;
        }
        BlockRef block = onPlane(against, face, a, b);
        if (block.type().equals(against.type()) && block.relative(face).isAir()) {
          found.add(block);
        }
      }
    }
    found.sort(Comparator.comparingInt((BlockRef block) -> Math.abs(block.x() - against.x())
        + Math.abs(block.y() - against.y()) + Math.abs(block.z() - against.z())));
    return found.size() > limit ? List.copyOf(found.subList(0, limit)) : found;
  }

  private static BlockRef onPlane(BlockRef origin, BlockFace face, int a, int b) {
    return switch (face) {
      case UP, DOWN -> origin.relative(a, 0, b);
      case NORTH, SOUTH -> origin.relative(a, b, 0);
      default -> origin.relative(0, a, b);
    };
  }

  private static BlockFace faceBetween(BlockRef against, BlockRef placed) {
    int dx = placed.x() - against.x();
    int dy = placed.y() - against.y();
    int dz = placed.z() - against.z();
    for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
        BlockFace.EAST, BlockFace.WEST}) {
      BlockRef step = against.relative(face);
      if (step.x() - against.x() == dx && step.y() - against.y() == dy && step.z() - against.z() == dz) {
        return face;
      }
    }
    return null;
  }

  @ConfigDescription("Under your own Haste brew, Builder's Wand fills reach into the ring past the wand's face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra blocks each fill places at levels 1, 2 and 3.", impact = "Higher values fill larger faces.")
    int[] extraBlocksByLevel = {4, 8, 12};
    @ConfigDoc(value = "Ticks of Haste each fill burns at levels 1, 2 and 3.", impact = "Lower values make the potion last through more fills.")
    int[] hasteSpentTicksByLevel = {60, 40, 20};
  }
}
