package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Discovery, second ability: every experience point you collect fills Tidal Ward, wet or dry and
 * through its damage pause, a ward cap bonus applies while you hold enough levels, and the ward keeps its hearts while
 * you keep collecting.
 */
public final class TideOfKnowledge extends PairAbility<TideOfKnowledge.Config> {
  private static final Id CAP_SOURCE = Id.adapt("seaborne/tide_of_knowledge");
  private static final long SECOND = 1_000L;

  private final Map<UUID, Budget> budgets = playerState();
  private final Map<UUID, Long> cued = playerState();
  private final Set<UUID> bonused = ConcurrentHashMap.newKeySet();

  /** Ward points granted in the current one second window. */
  private static final class Budget {
    long windowStart;
    double spent;
  }

  public TideOfKnowledge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(SeaborneTidalWard.ID);
    setInterval(500);
  }

  @Override
  public void unregister() {
    SeaborneTidalWard ward = SeaborneKit.ward();
    if (ward != null) {
      for (UUID player : bonused) {
        ward.capBonus(player, CAP_SOURCE, 0D);
      }
    }
    bonused.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().shareByLevel, level), 2), 1);
    statLore(v, "+" + Format.f(byLevel(getConfig().capBonusByLevel, level), 0), 2);
    statLore(v, String.valueOf(getConfig().levelThreshold), 3);
  }

  @Override
  public void onTick() {
    SeaborneTidalWard ward = SeaborneKit.ward();
    if (ward == null) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> refreshCap(player, ward));
      }
    }
    for (UUID id : Set.copyOf(bonused)) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player == null || !player.isOnline() || getActiveLevel(player) <= 0) {
        ward.capBonus(id, CAP_SOURCE, 0D);
        bonused.remove(id);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    PlayerRef player = e.player();
    if (e.amount() <= 0 || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerExpChangeEvent e = context(PlayerExpChangeEvent.class);
    SeaborneTidalWard ward = SeaborneKit.ward();
    if (e == null || ward == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().millis();
    refreshCap(player, ward);
    ward.holdDrain(player.uuid(), now + getConfig().holdMillis);
    double wanted = e.amount() * byLevel(getConfig().shareByLevel, use.level());
    double granted = SeaborneKit.addWard(player, Math.min(wanted, allowance(player, now)));
    if (granted <= 0D) {
      return Outcome.MISSED;
    }
    spend(player, now, granted);
    addStat(player, "seaborne.tide-of-knowledge.ward", granted);
    shimmer(player, now);
    return Outcome.QUIET;
  }

  /** Raises the ward cap while the player holds enough levels, lowers it when they do not. */
  private void refreshCap(PlayerRef player, SeaborneTidalWard ward) {
    int level = getActiveLevel(player);
    if (level > 0 && player.level() >= getConfig().levelThreshold) {
      ward.capBonus(player.uuid(), CAP_SOURCE, byLevel(getConfig().capBonusByLevel, level));
      bonused.add(player.uuid());
    } else {
      ward.capBonus(player.uuid(), CAP_SOURCE, 0D);
      bonused.remove(player.uuid());
    }
  }

  /** Ward points the player may still be given in this second. */
  private double allowance(PlayerRef player, long now) {
    Budget budget = budgets.get(player.uuid());
    if (budget == null || now - budget.windowStart >= SECOND) {
      return getConfig().maxPointsPerSecond;
    }
    return Math.max(0D, getConfig().maxPointsPerSecond - budget.spent);
  }

  private void spend(PlayerRef player, long now, double points) {
    Budget budget = budgets.computeIfAbsent(player.uuid(), (UUID ignored) -> new Budget());
    if (now - budget.windowStart >= SECOND) {
      budget.windowStart = now;
      budget.spent = 0D;
    }
    budget.spent += points;
  }

  private void shimmer(PlayerRef player, long now) {
    Long last = cued.get(player.uuid());
    if (last != null && now - last < getConfig().cueGapMillis) {
      return;
    }
    cued.put(player.uuid(), now);
    cue(player.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.TIDE_OF_KNOWLEDGE, FxArgs.EMPTY),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.8F), 6, 0.3D, 0.4D, 0.3D, 0.2D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 1.7F));
  }

  @ConfigDescription("Experience you collect fills your Tidal Ward, wet or dry, even mid-fight. With enough levels your ward holds more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ward points added per experience point collected, at levels 1, 2 and 3.", impact = "Higher values refill the ward faster from the same orbs.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Points added to the ward cap while you hold the level threshold, at levels 1, 2 and 3.", impact = "Higher values let a high level player hold a bigger ward.")
    double[] capBonusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Experience levels you must hold for the ward cap bonus.", impact = "Lower values give the bonus sooner.")
    int levelThreshold = 30;
    @ConfigDoc(value = "Most ward points experience can add per second.", impact = "Higher values let a burst of orbs fill the ward at once.")
    double maxPointsPerSecond = 4D;
    @ConfigDoc(value = "How long after the last orb the ward stops draining, in milliseconds.", impact = "Higher values keep the ward longer after a fight.")
    long holdMillis = 10_000L;
    @ConfigDoc(value = "Least time between two shimmers on the absorption hearts, in milliseconds.", impact = "Lower values draw the shimmer for more orbs.")
    long cueGapMillis = 400L;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
