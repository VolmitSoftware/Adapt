package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Nether, third ability: look at a lava lake for a moment and Insight draws the shortest crossing
 * from where you look, with the food a Lava Walker crossing of it costs.
 */
public final class LavaReading extends PairAbility<LavaReading.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id LINE_BLOCK = Id.minecraft("orange_stained_glass");
  private static final Rgb LINE_COLOR = new Rgb(255, 140, 30);
  private static final int DIRECTIONS = 16;

  private final Map<UUID, Gaze> gazes = playerState();

  public LavaReading(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> look(player));
      }
    }
  }

  private void look(PlayerRef player) {
    int level = getActiveLevel(player);
    Loc eye = player.eyeLocation();
    BlockRef looked = level <= 0 ? null
        : player.world().rayTraceBlock(eye.position(), eye.direction(), getConfig().lookReach, true);
    if (looked == null || !LAVA.equals(looked.type())) {
      gazes.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    Gaze gaze = gazes.get(player.uuid());
    if (gaze == null) {
      gazes.put(player.uuid(), new Gaze(now, false));
      return;
    }
    if (!gaze.read() && now - gaze.since() >= getConfig().lookMillis) {
      gazes.put(player.uuid(), new Gaze(gaze.since(), true));
      fire(player, null, looked.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gazes.remove(e.player().uuid());
    ViewerDisplayPort.current().clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    Crossing crossing = shortest(at.world().blockAt(at), reach(use.level()));
    if (crossing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc start = crossing.from().location().add(0.5D, 1.05D, 0.5D);
    Loc end = crossing.to().location().add(0.5D, 1.05D, 0.5D);
    ViewerDisplayPort.current().showLine(getId().toString(), "crossing", player, start, end,
        AdaptApi.platform().host().items().blockState(LINE_BLOCK), LINE_COLOR, 0.12D, getConfig().lineTicks);
    int food = (int) Math.ceil(crossing.blocks() * getConfig().foodPerBlock);
    HudStatus.ambient(player, this, TextFormat.GOLD + text("crossing").withMarkup("blocks", TextFormat.WHITE
        + String.valueOf(crossing.blocks())).withMarkup("food", TextFormat.WHITE + String.valueOf(food)).resolve());
    return Outcome.INSTANT;
  }

  /**
   * The shortest straight run of lava through {@code lava}: in each of 16 directions, the lava between the shores on
   * both sides of it, both found within {@code reach} blocks. Null when no direction reaches land on both sides.
   */
  static @Nullable Crossing shortest(BlockRef lava, int reach) {
    Crossing best = null;
    for (int direction = 0; direction < DIRECTIONS / 2; direction++) {
      double angle = (Math.PI * 2D * direction) / DIRECTIONS;
      double dx = Math.cos(angle);
      double dz = Math.sin(angle);
      BlockRef ahead = shore(lava, dx, dz, reach);
      BlockRef behind = shore(lava, -dx, -dz, reach);
      if (ahead == null || behind == null) {
        continue;
      }
      int blocks = (int) Math.round(Math.sqrt(Math.pow(ahead.x() - behind.x(), 2) + Math.pow(ahead.z() - behind.z(), 2))) - 1;
      if (best == null || blocks < best.blocks()) {
        best = new Crossing(behind, ahead, Math.max(1, blocks));
      }
    }
    return best;
  }

  private static @Nullable BlockRef shore(BlockRef lava, double dx, double dz, int reach) {
    WorldRef world = lava.world();
    for (int step = 1; step <= reach; step++) {
      int x = lava.x() + (int) Math.round(dx * step);
      int z = lava.z() + (int) Math.round(dz * step);
      if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
        return null;
      }
      BlockRef block = world.blockAt(x, lava.y(), z);
      if (LAVA.equals(block.type())) {
        continue;
      }
      return block.isSolid() ? block : null;
    }
    return null;
  }

  @Override
  public void unregister() {
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  private record Gaze(long since, boolean read) {
  }

  /** A straight crossing between two shore blocks over {@code blocks} blocks of lava. */
  record Crossing(BlockRef from, BlockRef to, int blocks) {
  }

  @ConfigDescription("Look at lava for a moment and Insight draws the shortest crossing with its food cost.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest crossing read at levels 1, 2 and 3, in blocks each way.", impact = "Higher values read wider lakes.")
    int[] reachByLevel = {16, 32, 48};
    @ConfigDoc(value = "How long you look at the lava before it is read, in milliseconds.", impact = "Lower values read faster.")
    long lookMillis = 1000L;
    @ConfigDoc(value = "Farthest lava you can read from, in blocks.", impact = "Higher values read lava farther away.")
    double lookReach = 32D;
    @ConfigDoc(value = "Food a Lava Walker crossing costs per block of lava, for the estimate shown.", impact = "Match it to Lava Walker's cost.")
    double foodPerBlock = 0.25D;
    @ConfigDoc(value = "How long the crossing line shows, in ticks.", impact = "Higher values keep the line up longer.")
    int lineTicks = 100;
  }
}
