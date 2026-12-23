package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Absorption that builds while you are in water or rain, up to a cap per level. The ward only ever holds its own
 * points: it never refills absorption from other sources, any hit pauses it, and once you are dry it drains away.
 */
public class SeaborneTidalWard extends SimpleAdaptation<SeaborneTidalWard.Config> {
  public static final Id ID = Id.adapt("seaborne/pressure_diver");
  public static final List<PlatformNeed> NEEDS = List.of(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  private static final String ABSORPTION_SLOT = "tidal-ward";
  private static final long TICK_MILLIS = 500L;

  public final Map<UUID, Ward> wards = playerState();
  private final Map<UUID, Map<Id, Double>> capBonuses = playerState();
  private final Map<UUID, Long> drainHolds = playerState();
  private final Map<UUID, Exempt> pauseExempts = playerState();

  public SeaborneTidalWard() {
    super(ID);
    needs(NEEDS.toArray(new PlatformNeed[0]));
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.tidal_ward");
    setIcon(Id.minecraft("nautilus_shell"));
    setInterval(TICK_MILLIS);
  }


  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getCap(level) / 2D, 1) + " ♥", 1);
    statLore(v, Format.f(getGainPerSecond(level) / 2D, 2) + " ♥", 2);
    statLore(v, Format.duration(getPauseMillis(level), 1), 3);
    statLore(v, Format.duration(getLingerMillis(level), 1), 4);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef p = player.player();
    if (getActiveLevel(p) <= 0) {
      drop(p);
    }
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile adaptPlayer : learnedCandidates(now)) {
      PlayerRef player = adaptPlayer.player();
      withPlayerThread(player, () -> refresh(player, System.currentTimeMillis(), TICK_MILLIS / 1000D));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      Ward ward = wards.get(player.uuid());
      if (ward != null) {
        ward.hitAt = System.currentTimeMillis();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drop(e.player());
  }

  @Override
  public void unregister() {
    List<UUID> held = new ArrayList<>(wards.keySet());
    super.unregister();
    for (UUID id : held) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> drop(player));
      }
    }
    wards.clear();
  }

  /** Builds, holds or drains the player's ward over {@code seconds}; Leviathan drives it for holders who lack the original. */
  public void refresh(PlayerRef player, long now, double seconds) {
    if (!player.isOnline() || !maxAbsorptionAvailable()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      drop(player);
      return;
    }

    Ward ward = wards.computeIfAbsent(player.uuid(), (UUID ignored) -> new Ward());
    ward.points = Math.min(ward.points, Math.max(0D, player.absorption()));
    boolean wet = SeaborneWet.isWet(player);
    if (wet) {
      ward.wetAt = now;
    }

    double before = ward.points;
    double cap = getCap(player.uuid(), level);
    Exempt exempt = pauseExempts.get(player.uuid());
    boolean exempted = exempt != null && now < exempt.until();
    if (wet && (masterworked(player) || now - ward.hitAt >= getPauseMillis(level))) {
      ward.points = Math.min(cap, ward.points + getGainPerSecond(level) * seconds);
    } else if (wet && exempted) {
      ward.points = Math.min(cap, ward.points + getGainPerSecond(level) * exempt.rateFactor() * seconds);
    } else if (!wet && now - ward.wetAt >= getLingerMillis(level) && !holding(player.uuid(), now)) {
      ward.points = Math.max(0D, ward.points - Math.max(0D, getConfig().drainPerSecond) * seconds);
    }

    apply(player, ward, before);
    if (ward.points <= 0D && !wet) {
      wards.remove(player.uuid());
    }
  }

  public void apply(PlayerRef player, Ward ward, double before) {
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (ward.points > 0D) {
      attributes.apply(player, getId().toString(), ABSORPTION_SLOT, Attributes.MAX_ABSORPTION, ward.points,
          AttributeOperation.ADD_VALUE);
    } else {
      attributes.remove(player, getId().toString(), ABSORPTION_SLOT, Attributes.MAX_ABSORPTION);
    }
    double maximum = attributes.value(player, Attributes.MAX_ABSORPTION);
    double current = player.absorption();
    double target = Math.max(0D, current + (ward.points - before));
    if (!Double.isNaN(maximum)) {
      target = Math.min(target, Math.max(0D, maximum));
    }
    if (Double.compare(target, current) != 0) {
      player.setAbsorption(target);
    }
    shell(player, ward.points);
    if (before <= 0D && ward.points > 0D) {
      Loc chest = player.location().add(0D, 1.0D, 0D);
      cue(chest, new FxCue(SeaborneDeclarations.Cues.WARD_RAISE, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_CONDUIT_ACTIVATE, 0.5F, 1.4F));
      if (!LayerPort.current().available() && Looks.drawn(FxKind.AESTHETIC)) {
        Looks.shell(this, chest, 0.85D, false, 14, new Rgb(92, 190, 230), FxKind.AESTHETIC, player);
      }
    }
  }

  /** Adds {@code points} to the player's ward cap under {@code source}; 0 removes that source's share. */
  public void capBonus(UUID player, Id source, double points) {
    if (points == 0D) {
      Map<Id, Double> bonuses = capBonuses.get(player);
      if (bonuses != null) {
        bonuses.remove(source);
        if (bonuses.isEmpty()) {
          capBonuses.remove(player, bonuses);
        }
      }
      return;
    }
    capBonuses.computeIfAbsent(player, (UUID ignored) -> new ConcurrentHashMap<>()).put(source, points);
  }

  /** The ward cap for the player at {@code level}: {@link #getCap(int)} plus every cap bonus, never below 0. */
  public double getCap(UUID player, int level) {
    double cap = getCap(level);
    Map<Id, Double> bonuses = capBonuses.get(player);
    if (bonuses != null) {
      for (double bonus : bonuses.values()) {
        cap += bonus;
      }
    }
    return Math.max(0D, cap);
  }

  /** Keeps the player's ward from draining until {@code untilMillis}, even when dry; it still never builds dry. */
  public void holdDrain(UUID player, long untilMillis) {
    drainHolds.merge(player, untilMillis, Math::max);
  }

  private boolean holding(UUID player, long now) {
    Long until = drainHolds.get(player);
    if (until == null) {
      return false;
    }
    if (now < until) {
      return true;
    }
    drainHolds.remove(player, until);
    return false;
  }

  /**
   * Lets the ward keep building while wet through the post-hit pause until {@code untilMillis}, at {@code rateFactor}
   * of its rate and under its own cap.
   */
  public void pauseExempt(PlayerRef player, long untilMillis, double rateFactor) {
    pauseExempts.put(player.uuid(), new Exempt(untilMillis, Math.max(0D, rateFactor)));
  }

  /** Whether the player is inside the ward's post-hit pause right now. */
  public boolean paused(PlayerRef player) {
    Ward ward = wards.get(player.uuid());
    int level = getActiveLevel(player);
    return ward != null && level > 0 && System.currentTimeMillis() - ward.hitAt < getPauseMillis(level);
  }

  /** Takes the ward's own points away and forgets the player. */
  public void drop(PlayerRef player) {
    capBonuses.remove(player.uuid());
    drainHolds.remove(player.uuid());
    pauseExempts.remove(player.uuid());
    Ward ward = wards.remove(player.uuid());
    if (ward == null) {
      return;
    }
    double held = Math.min(ward.points, Math.max(0D, player.absorption()));
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.remove(player, getId().toString(), ABSORPTION_SLOT, Attributes.MAX_ABSORPTION);
    double maximum = attributes.value(player, Attributes.MAX_ABSORPTION);
    double left = Math.max(0D, player.absorption() - held);
    if (!Double.isNaN(maximum)) {
      left = Math.min(left, Math.max(0D, maximum));
    }
    player.setAbsorption(left);
    shell(player, 0D);
    if (held > 0D) {
      cue(player.location().add(0D, 1.0D, 0D), new FxCue(SeaborneDeclarations.Cues.WARD_BURST, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .particle(Particles.SPLASH, 8, 0D, 0.4D, 0D, 0.3D, 0.05D)
          .sound(Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.3F, 1.2F));
    }
  }

  /** The water shell layer on the player, its thickness in tenths of a point; gone when the ward is empty. */
  public static void shell(PlayerRef player, double points) {
    if (!LayerPort.current().available()) {
      return;
    }
    if (points <= 0D) {
      LayerPort.current().hide(player, SeaborneDeclarations.Layers.WATER_SHELL);
      return;
    }
    LayerPort.current().show(player, LayerSpec.of(SeaborneDeclarations.Layers.WATER_SHELL)
        .value((int) Math.round(points * 10D)));
  }

  /** Absorption points the ward holds for the player right now; 0 when it holds none. */
  public double held(PlayerRef player) {
    Ward ward = wards.get(player.uuid());
    return ward == null ? 0D : ward.points;
  }

  private static boolean maxAbsorptionAvailable() {
    return AdaptApi.platform().host().registries().exists(RegistryKind.ATTRIBUTE, Attributes.MAX_ABSORPTION)
        || AdaptAttributeService.get().isEmulated(Attributes.MAX_ABSORPTION);
  }

  public double getCap(int level) {
    return Math.max(0D, getConfig().capAtLevelOne + progress(level) * (getConfig().capAtTopLevel - getConfig().capAtLevelOne));
  }

  public double getGainPerSecond(int level) {
    return Math.max(0D, getConfig().gainPerSecondAtLevelOne
        + progress(level) * (getConfig().gainPerSecondAtTopLevel - getConfig().gainPerSecondAtLevelOne));
  }

  long getPauseMillis(int level) {
    return Math.max(0L, Math.round(getConfig().pauseMillisAtLevelOne
        + progress(level) * (getConfig().pauseMillisAtTopLevel - getConfig().pauseMillisAtLevelOne)));
  }

  long getLingerMillis(int level) {
    return Math.max(0L, Math.round(getConfig().lingerMillisAtLevelOne
        + progress(level) * (getConfig().lingerMillisAtTopLevel - getConfig().lingerMillisAtLevelOne)));
  }

  private double progress(int level) {
    int max = getMaxLevel();
    return max <= 1 ? 1D : Math.max(0D, Math.min(1D, (level - 1D) / (max - 1D)));
  }

  private record Exempt(long until, double rateFactor) {
  }

  public static final class Ward {
    public double points;
    private long wetAt;
    private long hitAt;
  }

  @ConfigDescription("Absorption hearts build while you are in water or rain, up to a cap; any hit pauses the ward and it drains away soon after you dry off.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Most absorption health the ward holds at level 1; two health points show as one heart.", impact = "Higher values soak more damage.")
    double capAtLevelOne = 4;
    @ConfigDoc(value = "Most absorption health the ward holds at the top level.", impact = "Higher values soak more damage at the top level.")
    double capAtTopLevel = 12;
    @ConfigDoc(value = "Absorption health the ward gains each second while you are wet, at level 1.", impact = "Higher values refill the ward faster.")
    double gainPerSecondAtLevelOne = 0.5;
    @ConfigDoc(value = "Absorption health the ward gains each second while you are wet, at the top level.", impact = "Higher values refill the ward faster at the top level.")
    double gainPerSecondAtTopLevel = 1;
    @ConfigDoc(value = "Time the ward stops building after you take damage, at level 1, in milliseconds.", impact = "Higher values keep the ward from refilling during a fight.")
    double pauseMillisAtLevelOne = 6000;
    @ConfigDoc(value = "Time the ward stops building after you take damage, at the top level, in milliseconds.", impact = "Lower values let the ward refill sooner after a hit.")
    double pauseMillisAtTopLevel = 4000;
    @ConfigDoc(value = "Time the ward keeps its hearts after you dry off, at level 1, in milliseconds.", impact = "Higher values let you carry the ward out of the water.")
    double lingerMillisAtLevelOne = 2000;
    @ConfigDoc(value = "Time the ward keeps its hearts after you dry off, at the top level, in milliseconds.", impact = "Higher values let you carry the ward farther at the top level.")
    double lingerMillisAtTopLevel = 6000;
    @ConfigDoc(value = "Absorption health the ward loses each second once you are dry and the linger time is over.", impact = "Higher values drain the ward faster on land.")
    double drainPerSecond = 2;

    public Config() {
      baseCost = 3;
      initialCost = 2;
      costFactor = 0.6;
      maxLevel = 5;
    }
  }
}
