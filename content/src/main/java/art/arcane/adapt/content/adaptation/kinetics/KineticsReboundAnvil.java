package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class KineticsReboundAnvil extends SimpleAdaptation<KineticsReboundAnvil.Config> {
  public static final Id ID = Id.adapt("kinetics/rebound_anvil");
  public static final PlayerPreference<CommonPreferences.Toggle> BOUNCE = CommonPreferences.toggle("bounce", Text.key("adapt.kineticsreboundanvil.preferences.preference_bounce"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> CUSHION = CommonPreferences.toggle("cushion", Text.key("adapt.kineticsreboundanvil.preferences.preference_cushion"), CommonPreferences.Toggle.ON);

  private static final String SLOT_COIL = "coil";
  private static final String SLOT_CUSHION = "cushion";

  private final Map<UUID, Long> coiledUntil = playerState();
  private final Map<UUID, Integer> skyfallChains = playerState();
  private final Map<UUID, Float> keptFalls = playerState();
  private final KineticsLandingWatch landings = new KineticsLandingWatch(playerState(), playerState());

  public KineticsReboundAnvil() {
    super(ID);
    needs(PlatformNeed.item("mace"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("slime_block"));
    setInterval(9999);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BOUNCE, CUSHION);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getWindowTicks(level) * 50D, 1), 1);
    statLore(v, Format.pc(getFallRelief(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    if (!smashLands(e.originalResult(), e.result())) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    keptFalls.remove(p.uuid());
    Skyfall.smash(this, p, bouncing(p));
    coil(p, level);
    addStat(p, "kinetics.rebound.windows", 1);
  }

  /** Masterwork: every landing inside the coil window coils the legs again, so the window starts over. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (coiledUntil.isEmpty()) {
      return;
    }
    restoreFall(e);
    Long until = coiledUntil.get(e.player().uuid());
    if (until == null) {
      return;
    }
    if (System.currentTimeMillis() >= until) {
      coiledUntil.remove(e.player().uuid());
      keptFalls.remove(e.player().uuid());
      landings.forget(e.player().uuid());
      return;
    }
    landings.observe(this, e, this::recoil);
  }

  /** Every smash nudges its player up, and any step up resets the fall, so the kept height returns on each step down. */
  private void restoreFall(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    Float kept = keptFalls.isEmpty() ? null : keptFalls.get(p.uuid());
    if (kept == null) {
      return;
    }
    if (p.isOnGround() || p.isInWater()) {
      keptFalls.remove(p.uuid());
    } else if (e.to().y() < e.from().y() && p.fallDistance() < kept) {
      p.setFallDistance(kept);
    }
  }

  private void recoil(PlayerRef p, PlayerMoveEvent e) {
    Long until = coiledUntil.get(p.uuid());
    int level = getActiveLevel(p);
    if (until == null || System.currentTimeMillis() >= until || level <= 0 || !masterworked(p)) {
      return;
    }
    coil(p, level);
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    coiledUntil.remove(player.uuid());
    skyfallChains.remove(player.uuid());
    keptFalls.remove(player.uuid());
    landings.forget(player.uuid());
  }

  @Override
  public void unregister() {
    landings.clear();
    super.unregister();
  }

  private boolean bouncing(PlayerRef p) {
    Long until = coiledUntil.get(p.uuid());
    return until != null && System.currentTimeMillis() < until;
  }

  /** Skyfall: the smash keeps {@code height}, restored after vanilla resets the fall on the smash. */
  void keepFall(PlayerRef p, float height) {
    keptFalls.put(p.uuid(), height);
  }

  /** Skyfall: smashes in a row during the bounce so far. */
  int chain(PlayerRef p) {
    return skyfallChains.getOrDefault(p.uuid(), 0);
  }

  /** Skyfall: sets the smashes in a row so far; 0 ends the chain. */
  void chain(PlayerRef p, int chained) {
    if (chained <= 0) {
      skyfallChains.remove(p.uuid());
    } else {
      skyfallChains.put(p.uuid(), chained);
    }
  }

  private void coil(PlayerRef p, int level) {
    long windowTicks = getWindowTicks(level);
    if (masterworked(p)) {
      coiledUntil.put(p.uuid(), System.currentTimeMillis() + (windowTicks * 50L));
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (p.hasAttribute(Attributes.BOUNCINESS) && preferenceEnabled(p, BOUNCE)) {
      attributes.applyTimed(p, getId().toString(), SLOT_COIL, Attributes.BOUNCINESS, getBounciness(level), AttributeOperation.ADD_VALUE, windowTicks);
    }
    if (p.hasAttribute(Attributes.FALL_DAMAGE_MULTIPLIER) && preferenceEnabled(p, CUSHION)) {
      attributes.applyTimed(p, getId().toString(), SLOT_CUSHION, Attributes.FALL_DAMAGE_MULTIPLIER, -getFallRelief(level), AttributeOperation.ADD_MULTIPLIED_TOTAL, windowTicks);
    }
    LayerPort.current().show(p, LayerSpec.of(KineticsMotionIds.LAYER_SPRING).forTicks((int) windowTicks));
    cue(p, FxCue.of(KineticsMotionIds.CUE_SPRING), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
    });
  }

  static boolean smashLands(boolean originalResult, UseResult result) {
    return switch (result) {
      case ALLOW -> true;
      case DENY -> false;
      case DEFAULT -> originalResult;
    };
  }

  /** Skyfall: how many smashes in a row during the bounce keep their fall height. */
  public int getSkyfallChains() {
    return Math.max(0, getConfig().skyfallChains);
  }

  private double getBounciness(int level) {
    return getConfig().bouncinessBase + (getLevelPercent(level) * getConfig().bouncinessFactor);
  }

  private double getFallRelief(int level) {
    return getConfig().fallReliefBase + (getLevelPercent(level) * getConfig().fallReliefFactor);
  }

  private long getWindowTicks(int level) {
    return windowTicks(getConfig().windowTicksBase, getConfig().windowTicksFactor, getLevelPercent(level));
  }

  static long windowTicks(double base, double factor, double levelPercent) {
    return Math.max(1L, Math.round(base + (levelPercent * factor)));
  }

  @ConfigDescription("Each smash coils your legs: land springy and cushioned, ready for a second meteor.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Bounciness granted at level 0 progression after a smash.", impact = "Higher values spring low-level players higher when landing during the window.")
    double bouncinessBase = 0.5;
    @ConfigDoc(value = "Additional bounciness granted at maximum level progression.", impact = "Higher values spring max-level players higher when landing during the window.")
    double bouncinessFactor = 0.6;
    @ConfigDoc(value = "Fraction of fall damage removed at level 0 progression during the window.", impact = "Higher values cushion low-level landings more during the window.")
    double fallReliefBase = 0.4;
    @ConfigDoc(value = "Additional fraction of fall damage removed at maximum level progression.", impact = "Higher values cushion max-level landings more during the window.")
    double fallReliefFactor = 0.4;
    @ConfigDoc(value = "Duration in ticks of the rebound window at level 0 progression.", impact = "Higher values give low-level players longer to land the springy bounce.")
    double windowTicksBase = 40;
    @ConfigDoc(value = "Additional rebound window duration in ticks at maximum level progression.", impact = "Higher values give max-level players longer to land the springy bounce.")
    double windowTicksFactor = 30;
    @ConfigDoc(value = "Skyfall Mastery: smashes in a row during the bounce that keep your fall height.", impact = "Higher values let longer smash chains keep their full height.")
    int skyfallChains = 3;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
