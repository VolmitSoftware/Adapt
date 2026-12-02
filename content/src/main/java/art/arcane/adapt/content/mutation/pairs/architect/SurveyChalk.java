package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.excavation.ExcavationOreScan;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSeismicPing;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Excavation, third ability: a finished Chalk Line guide lights up the ore near its path, as
 * Seismic Ping shows it, so a road or tunnel can be planned around what is in the rock.
 */
public final class SurveyChalk extends PairAbility<SurveyChalk.Config> {
  private final Map<UUID, Integer> surveyed = playerState();

  public SurveyChalk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_ore"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().shownMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || ChalkWandItem.read(player.inventory().mainHand()) == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      List<Point> guide = guide(player);
      if (!guide.isEmpty() && !Integer.valueOf(guide.hashCode()).equals(surveyed.get(player.uuid()))) {
        surveyed.put(player.uuid(), guide.hashCode());
        fire(player, null, player.location(), false, new Guide(guide));
      }
    }, 1);
  }

  /** The guide a survey reads. */
  record Guide(List<Point> points) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Guide guide = context(Guide.class);
    if (guide == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> ores = ores(player.world(), guide.points(), byLevel(getConfig().widthByLevel, use.level()),
        getConfig().maxMarkers);
    if (ores.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().shownMillisByLevel, use.level()) / 50L);
    for (BlockRef ore : ores) {
      show(player, ore, ticks);
    }
    fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /** Ore within {@code width} blocks of the guide's cells, at most {@code most}, guide order. */
  List<BlockRef> ores(WorldRef world, List<Point> points, int width, int most) {
    List<BlockRef> found = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    int stride = Math.max(1, points.size() / Math.max(1, getConfig().maxGuideCells));
    for (int index = 0; index < points.size() && found.size() < most; index += stride) {
      Point point = points.get(index);
      for (int dx = -width; dx <= width && found.size() < most; dx++) {
        for (int dy = -width; dy <= width && found.size() < most; dy++) {
          for (int dz = -width; dz <= width && found.size() < most; dz++) {
            int x = point.x() + dx;
            int y = point.y() + dy;
            int z = point.z() + dz;
            if (y < world.minHeight() || y >= world.maxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)
                || !seen.add(pack(x, y, z))) {
              continue;
            }
            BlockRef block = world.blockAt(x, y, z);
            if (ExcavationOreScan.isOre(block.type())) {
              found.add(block);
            }
          }
        }
      }
    }
    return found;
  }

  private static long pack(int x, int y, int z) {
    return ((x & 0x3FFFFFFL) << 38) | ((z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
  }

  private void show(PlayerRef player, BlockRef ore, int ticks) {
    if (ArchitectMarks.block(player, getId().toString(), ore, ExcavationSeismicPing.oreTint(ore.type()), ticks)) {
      return;
    }
    BlockStateRef state = ore.state();
    Loc at = ore.location();
    BlockDisplayRef display = ore.world().spawnBlockDisplay(at, state, (BlockDisplayRef marker) -> {
      marker.setPersistent(false);
      marker.setGlowing(true);
      marker.setGlowColorOverride(ExcavationSeismicPing.oreTint(ore.type()));
    });
    if (display != null) {
      AdaptApi.scheduler().runEntity(display, display::remove, Math.max(1, ticks));
    }
  }

  private static List<Point> guide(PlayerRef player) {
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    return wand == null || chalk == null ? List.of() : chalk.guide(player, wand);
  }

  @ConfigDescription("A finished Chalk Line guide lights up ore near its path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks either side of the guide searched for ore at levels 1, 2 and 3.", impact = "Higher values show ore farther from the line.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long ore stays lit at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the survey up longer.")
    long[] shownMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Most ore blocks lit by one survey.", impact = "Higher values light more ore at more cost.")
    int maxMarkers = 48;
    @ConfigDoc(value = "Most guide cells searched; longer guides are sampled evenly.", impact = "Higher values search long guides more closely at more cost.")
    int maxGuideCells = 96;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
