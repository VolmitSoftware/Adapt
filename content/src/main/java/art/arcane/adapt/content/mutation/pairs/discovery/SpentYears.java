package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.chronos.ChronosBottle;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosRestoration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Chronos, third ability: when the carried bottles hold less time than an Instant Recall, Stasis
 * Field or Time Bomb costs, the missing seconds are drawn from experience levels. Bottle time is spent first; the
 * levels only cover the gap, and only for those three costs, never for Time in a Bottle's acceleration.
 */
public final class SpentYears extends PairAbility<SpentYears.Config> {
  static final Id CUE = Id.adapt("discovery/spent_years");

  private final Map<UUID, Long> halfPaidAt = new ConcurrentHashMap<>();
  private final Map<UUID, ChronosBottle.CostKind> asked = new ConcurrentHashMap<>();
  private Subscription payer = Subscription.NONE;
  private Subscription cooldown = Subscription.NONE;

  public SpentYears(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, secondsPerLevel(level), 1);
    statLore(v, "Recall, Stasis, Bomb", 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    payer = ChronosBottle.shortfallPayer(
        (PlayerRef player, ChronosBottle.CostKind kind) -> {
          boolean eligible = kind != ChronosBottle.CostKind.ACCELERATE && getActiveLevel(player) > 0 && player.level() >= 1;
          if (eligible) {
            asked.put(player.uuid(), kind);
          }
          return eligible;
        },
        this::draw);
    cooldown = ChronosInstantRecall.cooldownScale(this::recallScale);
  }

  @Override
  public void unregister() {
    payer.cancel();
    cooldown.cancel();
    payer = Subscription.NONE;
    cooldown = Subscription.NONE;
    halfPaidAt.clear();
    asked.clear();
    super.unregister();
  }

  /** The seconds the levels covered: all of the gap or none. */
  private int draw(PlayerRef player, double missing) {
    Draw draw = new Draw(missing, asked.getOrDefault(player.uuid(), ChronosBottle.CostKind.RECALL));
    return fire(player, null, player.location(), false, draw) ? draw.covered : 0;
  }

  @Override
  public Outcome run(BlockUse use) {
    Draw draw = context(Draw.class);
    PlayerRef player = use.player();
    if (draw == null || !Double.isFinite(draw.missing) || draw.missing <= 0D) {
      return Outcome.MISSED;
    }
    int levels = (int) Math.ceil(draw.missing / secondsPerLevel(use.level()));
    if (levels > player.level() || !ResistCost.spendLevels(player, levels)) {
      return Outcome.MISSED;
    }
    double stored = ChronosRestoration.storedSeconds(player.inventory());
    if (draw.kind == ChronosBottle.CostKind.RECALL && use.level() >= getConfig().cutLevel && draw.missing >= stored) {
      halfPaidAt.put(player.uuid(), AdaptApi.clock().millis());
    }
    draw.covered = (int) Math.ceil(draw.missing);
    cue(player.location(), new FxCue(CUE, FxArgs.builder().integer("levels", levels).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 12, 0D, 1D, 0D, 0.3D, 0.5D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4F, 0.6F));
    return Outcome.QUIET;
  }

  /** The multiplier on the next Instant Recall cooldown: shorter once when levels paid at least half of the recall. */
  double recallScale(PlayerRef player) {
    Long at = halfPaidAt.get(player.uuid());
    if (at == null) {
      return 1D;
    }
    halfPaidAt.remove(player.uuid());
    if (AdaptApi.clock().millis() - at > getConfig().cutWindowMillis || getActiveLevel(player) < getConfig().cutLevel) {
      return 1D;
    }
    return 1D - getConfig().recallCooldownCut;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    halfPaidAt.remove(e.player().uuid());
    asked.remove(e.player().uuid());
  }

  double secondsPerLevel(int level) {
    return Math.max(1D, byLevel(getConfig().secondsPerLevelByLevel, level));
  }

  private static final class Draw {
    final double missing;
    final ChronosBottle.CostKind kind;
    int covered;

    Draw(double missing, ChronosBottle.CostKind kind) {
      this.missing = missing;
      this.kind = kind;
    }
  }

  @ConfigDescription("When your bottles run dry, Instant Recall, Stasis Fields and Time Bombs spend your levels instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bottle seconds one experience level covers at levels 1, 2 and 3.", impact = "Higher values make each level pay for more time.")
    double[] secondsPerLevelByLevel = {15D, 20D, 30D};
    @ConfigDoc(value = "Share of the next Instant Recall cooldown that is cut when levels paid at least half of it.", impact = "Higher values bring the recall back sooner.")
    double recallCooldownCut = 0.25D;
    @ConfigDoc(value = "The ability level from which the cooldown cut applies.", impact = "Lower values give the cut to lower levels.")
    int cutLevel = 3;
    @ConfigDoc(value = "How long after the levels paid the cooldown cut still applies to the recall, in milliseconds.", impact = "Higher values tolerate a slower cast.")
    long cutWindowMillis = 10_000L;
  }
}
