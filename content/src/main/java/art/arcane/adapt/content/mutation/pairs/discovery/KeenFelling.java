package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Discovery leading Axes, second ability: Keen Eye picks out the heart log of a tree you look at, and breaking that
 * log with an axe brings the whole tree down.
 */
public final class KeenFelling extends PairAbility<KeenFelling.Config> {
  private static final Rgb HEART = new Rgb(120, 230, 90);
  private final Map<UUID, BlockPos> hearts = playerState();

  public KeenFelling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, maxLogs(level), 1);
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
        AdaptApi.scheduler().runEntity(player, () -> pick(player));
      }
    }
  }

  private void pick(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !ItemKinds.isAxe(player.inventory().mainHand())) {
      hearts.remove(player.uuid());
      return;
    }
    BlockRef looked = player.targetBlock(getConfig().lookReach);
    if (looked == null || !ItemKinds.isLog(looked.type())) {
      hearts.remove(player.uuid());
      return;
    }
    BlockRef heart = heart(looked, getConfig().trunkSearch);
    hearts.put(player.uuid(), heart.pos());
    KeenEyeScan.glimmer(this, player, heart, HEART, 14);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    BlockPos heart = hearts.get(player.uuid());
    if (heart == null || !heart.equals(block.pos()) || VEIN_MINED.get(block) || Timberfall.fells(block)
        || !ItemKinds.isAxe(player.inventory().mainHand()) || !ItemKinds.isLog(block.type())) {
      return;
    }
    hearts.remove(player.uuid());
    fire(player, null, block.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hearts.remove(e.player().uuid());
    ViewerDisplayPort.current().clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef origin = e.block();
    Id type = origin.type();
    int max = maxLogs(use.level());
    Set<BlockRef> logs = AxeFelling.scanWood(this, player, origin, getConfig().radius, max);
    BlockRef top = AxeFelling.trunkTop(this, origin, getConfig().trunkSearch);
    if (!top.equals(origin) && logs.size() < max) {
      logs.addAll(AxeFelling.scanWood(this, player, top, getConfig().radius, max - logs.size()));
    }
    logs.remove(origin);
    if (logs.isEmpty()) {
      return Outcome.MISSED;
    }
    VEIN_MINED.add(origin);
    AdaptApi.scheduler().runEntity(player, () -> AxeFelling.breakAll(this, player, origin, type, logs), 1);
    return Outcome.INSTANT;
  }

  /** The lowest log of the trunk the looked-at log belongs to, climbing down at most {@code search} blocks. */
  static BlockRef heart(BlockRef looked, int search) {
    BlockRef heart = looked;
    for (int step = 0; step < search; step++) {
      BlockRef below = heart.relative(BlockFace.DOWN);
      if (!below.type().equals(looked.type())) {
        break;
      }
      heart = below;
    }
    return heart;
  }

  @Override
  public void unregister() {
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  int maxLogs(int level) {
    return Math.max(1, byLevel(getConfig().maxLogsByLevel, level));
  }

  @ConfigDescription("Keen Eye marks the heart log of a tree you look at; breaking it with an axe fells the tree.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs felled at levels 1, 2 and 3.", impact = "Higher values fell bigger trees.")
    int[] maxLogsByLevel = {12, 20, 32};
    @ConfigDoc(value = "How far from the heart log the tree's logs are gathered, in blocks.", impact = "Higher values reach wider trees.")
    int radius = 6;
    @ConfigDoc(value = "How far up and down the trunk is followed, in blocks.", impact = "Higher values reach taller trunks.")
    int trunkSearch = 12;
    @ConfigDoc(value = "How far you can look at a log to mark its heart, in blocks.", impact = "Higher values mark from farther away.")
    int lookReach = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
