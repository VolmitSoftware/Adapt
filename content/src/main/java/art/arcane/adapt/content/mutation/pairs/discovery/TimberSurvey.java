package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Axes, first ability: Sixth Sense also points at the nearest wood you have never felled, and the
 * first log you fell of a new wood pays a bounty and refills Bark Hide.
 */
public final class TimberSurvey extends PairAbility<TimberSurvey.Config> {
  private static final String FELLED = "discovery.pairs.timber-survey.felled.";
  private static final double POINTS_PER_STACK = 4D;

  private final Cooldowns scans = cooldowns();

  public TimberSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_birch_log"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(bountyShare(level), 0), 1);
    statLore(v, refillStacks(level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && scans.isReady(player.uuid(), getConfig().scanMillis)) {
        scans.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player, data));
      }
    }
  }

  private void survey(PlayerRef player, PlayerProfile data) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef log = nearestUnfelled(player, data);
    if (log == null) {
      return;
    }
    Loc at = player.location();
    double dx = (log.x() + 0.5D) - at.x();
    double dz = (log.z() + 0.5D) - at.z();
    double distance = Math.max(1D, Math.sqrt((dx * dx) + (dz * dz)));
    HudStatus.ambient(player, this, TextFormat.GREEN + woodName(log.type()) + " " + TextFormat.YELLOW
        + DiscoverySixthSense.compassDirection(dx, dz) + " " + TextFormat.GRAY + Math.round(distance));
    DiscoverySixthSense.pointTowards(this, player, "wood", dx / distance, dz / distance, distance, 40);
  }

  /** The nearest surface log of a wood the player has never felled, sampled on a grid of columns around them. */
  @Nullable BlockRef nearestUnfelled(PlayerRef player, PlayerProfile data) {
    WorldRef world = player.world();
    Loc at = player.location();
    int reach = getConfig().reach;
    int step = Math.max(1, getConfig().gridStep);
    BlockRef best = null;
    double bestSquared = Double.MAX_VALUE;
    for (int dx = -reach; dx <= reach; dx += step) {
      for (int dz = -reach; dz <= reach; dz += step) {
        int x = at.blockX() + dx;
        int z = at.blockZ() + dz;
        if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
          continue;
        }
        int top = world.highestBlockY(x, z);
        for (int y = top; y > top - getConfig().canopyDepth && y > world.minHeight(); y--) {
          BlockRef block = world.blockAt(x, y, z);
          if (ItemKinds.isLog(block.type())) {
            double squared = (double) (dx * dx) + (dz * dz);
            if (squared < bestSquared && data.stat(FELLED + block.type()) <= 0) {
              best = block;
              bestSquared = squared;
            }
            break;
          }
        }
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (!ItemKinds.isLog(block.type()) || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    PlayerProfile data = getPlayer(player);
    if (data == null || data.stat(FELLED + block.type()) > 0) {
      return;
    }
    boolean farmed = Mutations.farmed(block);
    if (!farmed) {
      data.addStat(FELLED + block.type(), 1);
    }
    fire(player, null, block.center(), farmed);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    scans.clear(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.giveExp((int) Math.round(getConfig().bountyExperience * bountyShare(use.level())));
    refillBark(player, refillStacks(use.level()));
    cue(use.center(), new FxCue(Id.adapt("discovery/bark_chips"), FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 10, 0.5D));
    return Outcome.INSTANT;
  }

  /** Raises the player's absorption by {@code stacks} Bark Hide stacks, up to Bark Hide's ceiling. */
  static void refillBark(PlayerRef player, int stacks) {
    AttributeMod ceiling = player.modifier(Attributes.MAX_ABSORPTION,
        AdaptAttributeService.get().modifierKey(AxeBarkHide.ID.toString(), "bark"));
    if (ceiling == null || ceiling.amount() <= 0D) {
      return;
    }
    double target = player.absorption() + (stacks * POINTS_PER_STACK);
    player.setAbsorption(Math.max(player.absorption(), Math.min(ceiling.amount(), target)));
  }

  static String woodName(Id log) {
    return Format.capitalizeWords(log.path().replace("stripped_", "").replace("_log", "").replace("_wood", "").replace("_stem", "")
        .replace('_', ' '));
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  double bountyShare(int level) {
    return Math.max(0D, byLevel(getConfig().bountyShareByLevel, level));
  }

  int refillStacks(int level) {
    return Math.max(0, byLevel(getConfig().refillStacksByLevel, level));
  }

  @ConfigDescription("Sixth Sense points at wood you have never felled; your first log of a new wood pays a bounty and refills Bark Hide.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points of a full bounty, before the level's share.", impact = "Higher values pay more for a new wood.")
    int bountyExperience = 30;
    @ConfigDoc(value = "Share of the bounty paid at levels 1, 2 and 3.", impact = "Higher values pay more per new wood.")
    double[] bountyShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Bark Hide stacks refilled at levels 1, 2 and 3, never past Bark Hide's ceiling.", impact = "Higher values refill more absorption.")
    int[] refillStacksByLevel = {2, 4, 8};
    @ConfigDoc(value = "How far around you new wood is looked for, in blocks.", impact = "Higher values find wood farther away but sample more columns.")
    int reach = 32;
    @ConfigDoc(value = "Blocks between the sampled columns.", impact = "Lower values miss fewer trees but sample more columns.")
    int gridStep = 4;
    @ConfigDoc(value = "Blocks below the top of a column searched for a log.", impact = "Higher values see logs under deeper canopies.")
    int canopyDepth = 10;
    @ConfigDoc(value = "Milliseconds between wood searches for one player.", impact = "Higher values search less often.")
    long scanMillis = 4000L;
  }
}
