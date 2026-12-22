package art.arcane.adapt.content.adaptation.discovery.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryBetterMending;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryPolymath;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryUnity;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpShare;
import art.arcane.adapt.content.adaptation.discovery.WorldArmor;
import art.arcane.adapt.content.adaptation.discovery.XpMending;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Experimental Unity and Polymath fused: vanilla XP feeds your lowest skills, and every levelled skill adds to a
 * global XP-gain bonus. It also runs World Armor and Better Mending at their top levels; those originals stay kept for
 * every mutated player and stand down while this is held ({@link #covers}).
 */
public class UnityPrime extends SkillUpgrade<UnityPrime.Config> {
  public static final Id ID = Id.adapt("discovery/upgrade/unity_prime");
  /** Skill lines by level, then XP, lowest first. */
  public static final Comparator<SkillProgress> LOWEST_FIRST = Comparator.comparingInt(SkillProgress::level)
      .thenComparingDouble(SkillProgress::xp);

  private static final long REFRESH_INTERVAL_MILLIS = 2000L;
  private static final long MULTIPLIER_DURATION_MILLIS = 2600L;
  private final Map<UUID, Double> bonuses = playerState();
  private final WorldArmor armor = new WorldArmor(this, playerState());

  public UnityPrime() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("end_crystal"));
    setInterval(REFRESH_INTERVAL_MILLIS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getOrbXp(level, 1), 1), 1);
    statLore(v, getLowestSkills(level), 2);
    statLore(v, Format.pc(getPerSkillBonus(level), 1), 3);
    DiscoveryArmor worldArmor = original(DiscoveryArmor.class);
    if (worldArmor != null) {
      statLore(v, worldArmor.getMaxLevel(), 4);
    }
    DiscoveryBetterMending mending = original(DiscoveryBetterMending.class);
    if (mending != null) {
      statLore(v, mending.getMaxLevel(), 5);
    }
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, DiscoveryBetterMending.XP_RESERVE, DiscoveryBetterMending.REPAIR_LIMIT);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (!hasActiveAdaptation(player.player())) {
      player.endBoosts(getId().toString());
      armor.remove(player.player());
    }
  }

  /**
   * Whether the player holds the Unity Prime of {@code original}'s skill, which then runs World Armor and Better
   * Mending at their top levels in place of the kept originals.
   */
  public static boolean covers(Adaptation<?> original, PlayerRef player) {
    if (original == null || original.getSkill() == null || player == null) {
      return false;
    }
    for (Adaptation<?> upgrade : original.getSkill().getUpgrades()) {
      if (upgrade instanceof UnityPrime unity && unity.getActiveLevel(player) > 0) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (!XpMending.isPress(e) || !e.player().isSneaking()) {
      return;
    }
    mend(e.player(), e);
  }

  private void mend(PlayerRef player, @Nullable PlayerInteractEvent e) {
    DiscoveryBetterMending mending = original(DiscoveryBetterMending.class);
    if (mending == null || getActiveLevel(player) <= 0) {
      return;
    }
    XpMending.Press press = XpMending.mend(this, player, mending.rates(mending.getMaxLevel()), e);
    if (press.outcome() == XpMending.Outcome.MENDED) {
      addStat(player, "discovery.unity-prime.durability-restored", press.damageBefore() - press.damageAfter());
      mending.glint(player, press.damageBefore(), press.damageAfter());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || e.amount() <= 0) {
      return;
    }
    PlayerProfile adaptPlayer = getPlayer(player);
    if (adaptPlayer == null) {
      return;
    }

    List<SkillProgress> lowest = lowestSkills(adaptPlayer, getLowestSkills(level));
    double each = getOrbXp(level, Math.min(e.amount(), getConfig().maxOrbsPerGain));
    for (SkillProgress line : lowest) {
      DiscoveryXpShare.feed(line, each, getId() + ":distribution");
    }
    if (!lowest.isEmpty()) {
      addStat(player, "discovery.unity-prime.skills-fed", lowest.size());
      DiscoveryUnity unity = original(DiscoveryUnity.class);
      if (unity != null) {
        unity.shareGlint(player, lowest.get(0).skill());
      }
    }
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || !armor.isEmpty();
  }

  @Override
  public void onTick() {
    Set<UUID> ticked = new HashSet<>();
    for (PlayerProfile adaptPlayer : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = adaptPlayer.player();
      if (player != null && player.isOnline()) {
        ticked.add(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> boostOwned(player));
      }
    }
    for (UUID playerId : List.copyOf(armor.players())) {
      if (ticked.contains(playerId)) {
        continue;
      }
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null || !player.isOnline()) {
        armor.forget(playerId);
      } else {
        AdaptApi.scheduler().runEntity(player, () -> boostOwned(player));
      }
    }
  }

  @Override
  public void unregister() {
    armor.clear();
    super.unregister();
  }

  void boostOwned(PlayerRef player) {
    PlayerProfile data = getPlayer(player);
    if (data == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      data.endBoosts(getId().toString());
      bonuses.remove(player.uuid());
      armor.remove(player);
      return;
    }

    DiscoveryArmor worldArmor = original(DiscoveryArmor.class);
    if (worldArmor != null) {
      WorldArmor.Sample shell = armor.sample(player.location(), worldArmor.getMaxLevel());
      worldArmor.showChange(player, armor.toward(player, shell.armor()).after(), shell.block());
    }

    int levelled = DiscoveryXpShare.levelledSkills(data, getConfig().levelledSkillThreshold);
    double bonus = DiscoveryPolymath.totalBonus(levelled, getPerSkillBonus(level), getConfig().maxTotalBonus);
    if (bonus <= 0D) {
      return;
    }
    DiscoveryXpShare.boost(data, getId().toString(), bonus, MULTIPLIER_DURATION_MILLIS);
    Double previous = bonuses.put(player.uuid(), bonus);
    if (previous == null || bonus > previous) {
      cue(player, MutationCue.BOON);
    }
  }

  private <A extends Adaptation<?>> A original(Class<A> type) {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    return null;
  }

  public static List<SkillProgress> lowestSkills(PlayerProfile data, int count) {
    List<SkillProgress> lines = new ArrayList<>(data.skills());
    lines.sort(LOWEST_FIRST);
    return lines.subList(0, Math.min(Math.max(0, count), lines.size()));
  }

  double getOrbXp(int level, int orbs) {
    return DiscoveryXpShare.orbXp(getConfig().xpPerOrb, getLevelPercent(level), orbs);
  }

  int getLowestSkills(int level) {
    return Math.max(1, getConfig().lowestSkillsBase + level);
  }

  double getPerSkillBonus(int level) {
    return DiscoveryPolymath.perSkillBonus(getLevelPercent(level), getConfig().perSkillBonusBase, getConfig().perSkillBonusFactor);
  }

  @ConfigDescription("Vanilla XP feeds your lowest skills, every levelled skill raises all XP gains, and World Armor and Better Mending run at their top levels.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Skill XP per vanilla XP point at the top level; lower levels scale it down.", impact = "Higher values feed your lowest skills faster.")
    double xpPerOrb = 12;
    @ConfigDoc(value = "Most vanilla XP points counted from one pickup.", impact = "Higher values let big pickups feed more.")
    int maxOrbsPerGain = 5;
    @ConfigDoc(value = "Lowest skills fed by each pickup, before adding the level.", impact = "Higher values spread the XP over more skills.")
    int lowestSkillsBase = 0;
    @ConfigDoc(value = "Skill level a line must reach to count as levelled.", impact = "Higher values need deeper skills before they raise your gains.")
    int levelledSkillThreshold = 1;
    @ConfigDoc(value = "Global XP-gain bonus per levelled skill at level 1.", impact = "Higher values raise every gain more per skill.")
    double perSkillBonusBase = 0.02;
    @ConfigDoc(value = "Global XP-gain bonus per levelled skill gained across levels.", impact = "Higher values reward higher levels more.")
    double perSkillBonusFactor = 0.04;
    @ConfigDoc(value = "Largest combined global XP-gain bonus.", impact = "Higher values raise the ceiling of the stacked bonus.")
    double maxTotalBonus = 1.0;
  }
}
