package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Discovery leading Kinetics, second ability: at the top of a Moon Jump hop, Sixth Sense lists several structures
 * around you for a moment, from farther away.
 */
public final class SummitSurvey extends PairAbility<SummitSurvey.Config> {
  private static final int APEX_POLL_TICKS = 2;
  private static final int MAX_APEX_POLLS = 20;

  private final SenseSweep sweep = new SenseSweep();

  public SummitSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(KineticsMoonJump.ID);
    setInterval(100);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, listed(level), 1);
    statLore(v, "+" + Format.pc(rangeBonus(level), 0), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return sweep.busy();
  }

  @Override
  public void onTick() {
    sweep.tick();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && hops(player)) {
      AdaptApi.scheduler().runEntity(player, () -> awaitApex(player, 0), APEX_POLL_TICKS);
    }
  }

  /** Whether this jump is a Moon Jump hop: Featherweight's, which stands in for Moon Jump, or Moon Jump's own. */
  static boolean hops(PlayerRef player) {
    Featherweight featherweight = PairAbility.owned(Featherweight.ID, Featherweight.class);
    if (featherweight != null && featherweight.getActiveLevel(player) > 0) {
      return true;
    }
    KineticsMoonJump moon = PairAbility.owned(KineticsMoonJump.ID, KineticsMoonJump.class);
    if (moon == null || moon.getActiveLevel(player) <= 0) {
      return false;
    }
    KineticsMoonJump.Hop hop = moon.preference(player, KineticsMoonJump.HOP);
    return hop == KineticsMoonJump.Hop.ALWAYS || (hop == KineticsMoonJump.Hop.SNEAK && player.isSneaking());
  }

  /**
   * Waits for the top of the hop: the tick the server's velocity stops rising. The client's moves come in batches, so
   * a flat move tick does not mean the climb is over.
   */
  private void awaitApex(PlayerRef player, int polls) {
    if (!player.isOnline() || player.isOnGround()) {
      return;
    }
    if (player.velocity().y() > 0D && polls < MAX_APEX_POLLS) {
      AdaptApi.scheduler().runEntity(player, () -> awaitApex(player, polls + 1), APEX_POLL_TICKS);
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sweep.forget(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    sweep.begin(player, getConfig().baseRange * (1D + rangeBonus(level)), DiscoveryStructures.SENSED);
    int shows = Math.max(1, (int) (getConfig().listTicks / 20));
    for (int show = 1; show <= shows; show++) {
      AdaptApi.scheduler().runEntity(player, () -> list(player, listed(level)), show * 20L);
    }
    return Outcome.lasting(player, getConfig().listTicks);
  }

  private void list(PlayerRef player, int limit) {
    List<StructureSense.Sensed> found = sweep.nearest(player, limit);
    if (found.isEmpty()) {
      return;
    }
    Loc at = player.location();
    StringBuilder line = new StringBuilder();
    for (int index = 0; index < found.size(); index++) {
      StructureSense.Sensed sensed = found.get(index);
      double dx = sensed.x() - at.x();
      double dz = sensed.z() - at.z();
      double distance = Math.max(1D, Math.sqrt((dx * dx) + (dz * dz)));
      if (index > 0) {
        line.append(TextFormat.DARK_GRAY).append(" | ");
      }
      line.append(TextFormat.AQUA).append(sensed.symbol()).append(' ').append(TextFormat.WHITE).append(sensed.name())
          .append(' ').append(TextFormat.YELLOW).append(DiscoverySixthSense.compassDirection(dx, dz)).append(' ')
          .append(TextFormat.GRAY).append(Math.round(distance));
      DiscoverySixthSense.pointTowards(this, player, "summit-" + index, dx / distance, dz / distance, distance, 30);
    }
    HudStatus.ambient(player, this, line.toString());
  }

  @Override
  public void unregister() {
    sweep.close();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int listed(int level) {
    return Math.max(1, byLevel(getConfig().listedByLevel, level));
  }

  double rangeBonus(int level) {
    return Math.max(0D, byLevel(getConfig().rangeBonusByLevel, level));
  }

  @ConfigDescription("At the top of a Moon Jump, Sixth Sense lists several structures around you for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Structures listed at levels 1, 2 and 3.", impact = "Higher values list more structures at once.")
    int[] listedByLevel = {2, 3, 4};
    @ConfigDoc(value = "Search range before the level's bonus, in blocks.", impact = "Higher values find structures farther away but sweep more chunks.")
    double baseRange = 256D;
    @ConfigDoc(value = "Search range bonus at levels 1, 2 and 3, as a share.", impact = "Higher values search farther.")
    double[] rangeBonusByLevel = {0.25D, 0.5D, 1D};
    @ConfigDoc(value = "How long the list shows, in ticks.", impact = "Higher values keep the list up longer.")
    int listTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
