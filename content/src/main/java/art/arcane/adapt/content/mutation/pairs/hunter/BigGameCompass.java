package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.TrackersCompass;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Discovery, first ability: Omniscience, which stands in for Sixth Sense, points out the biggest wild
 * game near you. Big game (ravager, warden, elder guardian, bosses) stays on the compass while it is the quarry; elite
 * game (hoglin, polar bear and the like) is flagged once, and its species stays quiet for a while after. The quarry is
 * kept until it is gone or bigger game turns up, so a herd does not flick the marker between its members.
 */
public final class BigGameCompass extends PairAbility<BigGameCompass.Config> {
  private static final String OUTLINE = "big-game-outline";
  private static final String POINTER = "big-game-pointer";
  private static final int QUARRY_MARK_TICKS = 100;
  private static final int STRIP_TICKS = 50;
  private static final int BIG_TIER = 2;
  private static final int ELITE_TIER = 1;
  private final Map<UUID, UUID> quarries = playerState();
  private final Map<UUID, Map<Id, Long>> announced = playerState();

  public BigGameCompass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
    setInterval(2000);
    requires(Omniscience.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> sense(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    quarries.remove(e.player().uuid());
    announced.remove(e.player().uuid());
  }

  private void sense(PlayerRef player) {
    int level = getActiveLevel(player);
    LivingRef quarry = level <= 0 || HunterKit.level(player, Omniscience.ID) <= 0 ? null
        : pick(player, byLevel(getConfig().reachByLevel, level), quarries.get(player.uuid()));
    if (quarry == null) {
      if (quarries.remove(player.uuid()) != null) {
        unmark(player);
      }
      return;
    }
    boolean big = tier(quarry) == BIG_TIER;
    if (quarry.uuid().equals(quarries.get(player.uuid()))) {
      if (big) {
        show(player, quarry);
      }
      return;
    }
    Long last = announced.getOrDefault(player.uuid(), Map.of()).get(quarry.type());
    if (big || last == null || AdaptApi.clock().millis() - last > getConfig().speciesQuietMillis) {
      fire(player, quarry, null, false);
    } else if (quarries.put(player.uuid(), quarry.uuid()) != null) {
      unmark(player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef quarry = use.target();
    if (quarry == null) {
      return Outcome.MISSED;
    }
    quarries.put(use.player().uuid(), quarry.uuid());
    announced.computeIfAbsent(use.player().uuid(), (UUID id) -> new HashMap<>()).put(quarry.type(), AdaptApi.clock().millis());
    show(use.player(), quarry);
    HunterFidelity.outline(use.player(), OUTLINE, quarry, HunterFidelity.FOCUS, QUARRY_MARK_TICKS);
    return Outcome.INSTANT;
  }

  private static void unmark(PlayerRef player) {
    MarkPort.current().clearViewerKey(HunterFidelity.MARKS, OUTLINE, player.uuid());
    MarkPort.current().clearViewerKey(HunterFidelity.MARKS, POINTER, player.uuid());
  }

  /** A marker on the compass strip where the client draws one, else the text readout. */
  private void show(PlayerRef player, LivingRef quarry) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player) || !marks.pointer(HunterFidelity.MARKS, POINTER, player, quarry.location(),
        MarkPort.Pointer.COMPASS_STRIP, MarkStyle.outline(HunterFidelity.FOCUS), STRIP_TICKS)) {
      HunterKit.readout(this, player, quarry);
    }
  }

  /**
   * The current quarry while it is still a candidate and nothing bigger is in reach, else the nearest candidate of the
   * highest tier present.
   */
  private @Nullable LivingRef pick(PlayerRef player, double reach, @Nullable UUID current) {
    Loc at = player.location();
    Id followed = TrackersCompass.trackedKind(player);
    LivingRef kept = null;
    LivingRef best = null;
    int bestTier = 0;
    double bestSquared = reach * reach;
    for (EntityRef entity : player.nearbyEntities(reach, Math.min(reach, getConfig().verticalReach), reach)) {
      if (!(entity instanceof LivingRef living) || !candidate(player, living, followed)) {
        continue;
      }
      double squared = living.location().distanceSquared(at);
      if (squared > reach * reach) {
        continue;
      }
      int tier = tier(living);
      if (living.uuid().equals(current)) {
        kept = living;
      }
      if (tier > bestTier || (tier == bestTier && squared <= bestSquared)) {
        bestTier = tier;
        bestSquared = squared;
        best = living;
      }
    }
    return kept != null && tier(kept) >= bestTier ? kept : best;
  }

  private static boolean candidate(PlayerRef player, LivingRef living, @Nullable Id followed) {
    return living.isValid() && !living.isDead() && living.tameOwner() == null && !living.has(EntityTrait.GOLEM)
        && HunterBigGameHunter.isHuntedGame(living) && !living.type().equals(followed)
        && !Mutations.farmed(player, living);
  }

  private static int tier(LivingRef living) {
    return HunterBigGameHunter.isLargeQuarry(living) ? BIG_TIER : ELITE_TIER;
  }

  @ConfigDescription("Omniscience points out the biggest wild game near you: big game stays on the compass, elite game is flagged once per species.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the quarry is sensed at levels 1, 2 and 3, in blocks.", impact = "Higher values find big game farther away.")
    double[] reachByLevel = {64D, 96D, 128D};
    @ConfigDoc(value = "How far above and below you the search reaches, in blocks.", impact = "Higher values find quarry deeper underground but search more space.")
    double verticalReach = 48D;
    @ConfigDoc(value = "How long a species of elite game stays quiet after it was flagged, in milliseconds.", impact = "Higher values flag the same kind of beast less often.")
    long speciesQuietMillis = 300_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{7000L, 5000L, 3000L};
    }
  }
}
